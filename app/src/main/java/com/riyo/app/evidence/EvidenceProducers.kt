package com.riyo.app.evidence

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Deterministic, pure derivations from authoritative domain facts into evidence records (Freeze §13). Same inputs, same
 * zone and same [EvidenceSchema.RULE_VERSION] → the same records and ids, so replay and rebuild never duplicate.
 *
 * Inputs are content-free projections of Phase 1 rows; producers never receive titles, text, senders, amounts or places.
 */
object EvidenceProducers {
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR
    /** P9 (owner D8): minimum observed interval without a phone check, 30 minutes. */
    const val QUIET_MIN_MS = 30 * 60_000L
    /** Contract V4 ceilings the records inherit (owner D5). */
    const val EVENT_LEDGER_DAYS = 90
    const val USAGE_SESSION_DAYS = 14

    // ------------------------------------------------------------------ inputs (content-free projections)

    /** A stored notification, reduced to what the evidence may know. */
    data class NotificationFact(val packageName: String, val postedAt: Long, val keptQuiet: Boolean)
    /** An `event_ledger` row, kind/stage/lifecycle only. */
    data class LedgerFact(val id: Long, val packageName: String, val kindCode: Int, val stageCode: Int, val done: Boolean, val updates: Int, val startedAt: Long, val updatedAt: Long)
    /** Fio's short-lived usage rows: app sessions, screen-on periods, unlock instants. */
    data class UsageFacts(val appSessions: List<LongRange>, val screenOn: List<LongRange>, val unlocks: List<Long>)
    /** A Lio memory the user created or confirmed; [fromLocationSignal]: its prompt rested on "time at a place". */
    data class MomentFact(val id: Long, val start: Long, val end: Long, val manual: Boolean, val fromLocationSignal: Boolean)

    // ------------------------------------------------------------------ windows

    /** The 60-minute local-hour window containing [t] (P12), with its offset. */
    fun windowOf(t: Long, zone: ZoneId): Window {
        val start = Instant.ofEpochMilli(t).atZone(zone).truncatedTo(ChronoUnit.HOURS)
        val end = start.plusHours(1)
        return Window(start.toInstant().toEpochMilli(), end.toInstant().toEpochMilli(), start.offset.totalSeconds / 60)
    }

    /** Every local-hour window overlapping [from, to). */
    fun windowsBetween(from: Long, to: Long, zone: ZoneId): List<Window> {
        if (to <= from) return emptyList()
        val out = ArrayList<Window>()
        var w = windowOf(from, zone)
        while (w.start < to) { out += w; w = windowOf(w.end, zone) }
        return out
    }

    private fun overlap(a: LongRange, s: Long, e: Long): Long = (minOf(a.last, e) - maxOf(a.first, s)).coerceAtLeast(0)

    // ------------------------------------------------------------------ Dio

    /** NotificationSummary per package per window: received, surfaced, kept quiet ("held quietly" is still received). */
    fun notificationSummaries(facts: List<NotificationFact>, zone: ZoneId, retentionDays: Int, now: Long): List<EvidenceRecord> =
        facts.groupBy { windowOf(it.postedAt, zone) to it.packageName }.map { (key, list) ->
            val (w, pkg) = key
            val subject = "pkg:$pkg"
            EvidenceRecord(
                id = EvidenceSchema.id(EvidenceType.NOTIFICATION_SUMMARY, subject, w.start, w.end),
                schemaVersion = EvidenceSchema.VERSION, domain = Domain.DIO, type = EvidenceType.NOTIFICATION_SUMMARY,
                subjectRef = subject, start = w.start, end = w.end, offsetMinutes = w.offsetMinutes, observedAt = now,
                confidence = Confidence.HIGH, provenance = Provenance.OBSERVED, sourceKind = null,
                basisRefs = listOf("notifications:$subject:${w.start}"), consentScope = Consent.COLLECT_DIO,
                sensitivity = Sensitivity.B_CONTENT_FREE, retention = RetentionClass.NOTIFICATION_CONTENT,
                // The window's earliest possible notification goes first: the record goes with it (owner D5).
                expiresAt = w.start + retentionDays * DAY,
                summary = mapOf("received" to list.size.toLong(), "surfaced" to list.count { !it.keptQuiet }.toLong(),
                    "keptQuiet" to list.count { it.keptQuiet }.toLong()),
            )
        }.sortedWith(compareBy({ it.start }, { it.subjectRef }))

    /** DigitalEventSummary per ledger event: kind, stage, lifecycle, interval, package. */
    fun digitalEvents(facts: List<LedgerFact>, zone: ZoneId, now: Long): List<EvidenceRecord> = facts.map { f ->
        val subject = "ledger:${f.id}"
        EvidenceRecord(
            id = EvidenceSchema.id(EvidenceType.DIGITAL_EVENT_SUMMARY, subject, f.startedAt, f.startedAt),
            schemaVersion = EvidenceSchema.VERSION, domain = Domain.DIO, type = EvidenceType.DIGITAL_EVENT_SUMMARY,
            subjectRef = subject, start = f.startedAt, end = f.updatedAt,
            offsetMinutes = Instant.ofEpochMilli(f.startedAt).atZone(zone).offset.totalSeconds / 60, observedAt = now,
            confidence = Confidence.HIGH, provenance = Provenance.OBSERVED, sourceKind = null,
            basisRefs = listOf("event_ledger:${f.id}", "pkg:${f.packageName}"), consentScope = Consent.COLLECT_DIO,
            sensitivity = Sensitivity.B_CONTENT_FREE, retention = RetentionClass.EVENT_LEDGER,
            expiresAt = f.updatedAt + EVENT_LEDGER_DAYS * DAY,
            summary = mapOf("kind" to f.kindCode.toLong(), "stage" to f.stageCode.toLong(), "done" to if (f.done) 1L else 0L, "updates" to f.updates.toLong()),
        )
    }.sortedBy { it.start }

    // ------------------------------------------------------------------ Fio

    /**
     * AttentionWindow per local hour that has any coverage record: the reported coverage state, and counts only when the
     * whole window is COVERED (a count from a partly seen hour would read as a low hour). Owner D6: checks are counts.
     */
    fun attentionWindows(usage: UsageFacts, coverage: List<CoverageInterval>, zone: ZoneId, now: Long): List<EvidenceRecord> {
        val fio = coverage.filter { it.domain == Domain.FIO }
        if (fio.isEmpty()) return emptyList()
        return windowsBetween(fio.minOf { it.start }, minOf(fio.maxOf { it.end }, now), zone).mapNotNull { w ->
            if (w.end > now) return@mapNotNull null                                   // only finished windows
            val state = CoverageRules.stateOver(fio, w.start, w.end)
            val counts = if (state == CoverageState.COVERED) mapOf(
                "foregroundMs" to usage.appSessions.sumOf { overlap(it, w.start, w.end) },
                "sessions" to usage.appSessions.count { it.first in w.start until w.end }.toLong(),
                "checks" to usage.unlocks.count { it in w.start until w.end }.toLong(),
                "screenOnMs" to usage.screenOn.sumOf { overlap(it, w.start, w.end) },
            ) else emptyMap()
            EvidenceRecord(
                id = EvidenceSchema.id(EvidenceType.ATTENTION_WINDOW, SUBJECT_DEVICE, w.start, w.end),
                schemaVersion = EvidenceSchema.VERSION, domain = Domain.FIO, type = EvidenceType.ATTENTION_WINDOW,
                subjectRef = SUBJECT_DEVICE, start = w.start, end = w.end, offsetMinutes = w.offsetMinutes, observedAt = now,
                confidence = Confidence.HIGH, provenance = Provenance.OBSERVED, sourceKind = null,
                basisRefs = listOf("usage_sessions:${w.start}"), consentScope = Consent.COLLECT_FIO,
                sensitivity = Sensitivity.B_CONTENT_FREE, retention = RetentionClass.USAGE_SESSIONS,
                expiresAt = w.start + USAGE_SESSION_DAYS * DAY,
                summary = counts + ("coverage" to state.ordinal.toLong()),
            )
        }
    }

    /**
     * QuietPeriod (derived): a stretch of at least 30 minutes (P9) with no screen-on period and no unlock, lying wholly
     * inside COVERED Fio intervals. Unobserved, unpermitted or unknown time never becomes quiet (Freeze §10).
     */
    fun quietPeriods(usage: UsageFacts, coverage: List<CoverageInterval>, zone: ZoneId, now: Long): List<EvidenceRecord> {
        val covered = coverage.filter { it.domain == Domain.FIO && it.state == CoverageState.COVERED }
            .map { it.start..minOf(it.end, now) }.sortedBy { it.first }
        val busy = (usage.screenOn + usage.unlocks.map { it..it }).sortedBy { it.first }
        val out = ArrayList<EvidenceRecord>()
        for (c in covered) {
            var cursor = c.first
            for (b in busy) {
                if (b.last < c.first || b.first > c.last) continue
                if (b.first - cursor >= QUIET_MIN_MS) out += quiet(cursor, b.first, zone, now)
                cursor = maxOf(cursor, b.last)
            }
            // The stretch up to the end of covered time is only quiet if that coverage has ended (not still running).
            if (c.last < now && c.last - cursor >= QUIET_MIN_MS) out += quiet(cursor, c.last, zone, now)
        }
        return out
    }

    private fun quiet(start: Long, end: Long, zone: ZoneId, now: Long) = EvidenceRecord(
        id = EvidenceSchema.id(EvidenceType.QUIET_PERIOD, SUBJECT_DEVICE, start, end),
        schemaVersion = EvidenceSchema.VERSION, domain = Domain.FIO, type = EvidenceType.QUIET_PERIOD,
        subjectRef = SUBJECT_DEVICE, start = start, end = end, offsetMinutes = Instant.ofEpochMilli(start).atZone(zone).offset.totalSeconds / 60,
        observedAt = now, confidence = Confidence.HIGH, provenance = Provenance.OBSERVED, sourceKind = null,
        basisRefs = listOf("usage_sessions:$start-$end"), consentScope = Consent.COLLECT_FIO,
        sensitivity = Sensitivity.B_CONTENT_FREE, retention = RetentionClass.USAGE_SESSIONS,
        expiresAt = start + USAGE_SESSION_DAYS * DAY, summary = mapOf("durationMs" to end - start),
    )

    // ------------------------------------------------------------------ Lio

    /**
     * LifeMoment for each Moment the user created or confirmed (owner D1, LifeMoment answer). A prompt-confirmed Moment
     * whose prompt rested on "time at a place" is not indexed: location is not Phase 2 evidence. Nothing of the Moment's
     * text, place or phone counts is copied; the record only points at it.
     */
    fun lifeMoments(facts: List<MomentFact>, zone: ZoneId, now: Long): List<EvidenceRecord> =
        facts.filter { it.manual || !it.fromLocationSignal }.map { f ->
            val subject = "lio_memory:${f.id}"
            EvidenceRecord(
                id = EvidenceSchema.id(EvidenceType.LIFE_MOMENT, subject, f.start, f.end),
                schemaVersion = EvidenceSchema.VERSION, domain = Domain.LIO, type = EvidenceType.LIFE_MOMENT,
                subjectRef = subject, start = f.start, end = f.end, offsetMinutes = Instant.ofEpochMilli(f.start).atZone(zone).offset.totalSeconds / 60,
                observedAt = now, confidence = Confidence.HIGH, provenance = Provenance.CONFIRMED,
                sourceKind = if (f.manual) SourceKind.USER_CREATED else SourceKind.USER_CONFIRMED,
                basisRefs = listOf("lio_memories:${f.id}"), consentScope = Consent.COLLECT_LIO,
                sensitivity = Sensitivity.U_USER_CONTENT, retention = RetentionClass.USER_CONTENT, expiresAt = null,
                summary = emptyMap(),
            )
        }.sortedBy { it.start }

    const val SUBJECT_DEVICE = "device"
}
