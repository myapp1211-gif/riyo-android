package com.riyo.app.evidence

/*
 * PHASE 2A — TRUSTWORTHY EVIDENCE (docs/PHASE2A_PLAN.md §13–14; Freeze v1.0 §8–13, §28).
 *
 * The Shared Life Event Layer is an index and relationship record, not a store of facts: every record points back to an
 * authoritative domain store, is content-free by schema, append-only and versioned, carries its provenance, coverage and
 * consent scope, and never outlives the source it was derived from (source-derived evidence retention, owner D5).
 * Pure Kotlin: no Android, no database.
 */

/** Who owns the source. MIO is reserved for a later gate: it has no producer and nothing may publish under it (Freeze §13). */
enum class Domain { DIO, FIO, LIO, MIO }

/**
 * The closed type registry (Freeze §13). Adding a type is a contract change, not an engineering choice.
 * [PLACE_STAY] is vocabulary only: location is not collected in Phase 2 (owner D1); no emitter may exist.
 */
enum class EvidenceType(val domain: Domain, val emittable: Boolean = true) {
    NOTIFICATION_SUMMARY(Domain.DIO),
    DIGITAL_EVENT_SUMMARY(Domain.DIO),
    ATTENTION_WINDOW(Domain.FIO),
    QUIET_PERIOD(Domain.FIO),
    LIFE_MOMENT(Domain.LIO),
    PLACE_STAY(Domain.LIO, emittable = false),
}

/** Contract V4 provenance, three values only (Freeze §9). */
enum class Provenance { OBSERVED, INFERRED, CONFIRMED }

/** Only with [Provenance.CONFIRMED]: how the user made it so. */
enum class SourceKind { USER_CREATED, USER_CONFIRMED, USER_CORRECTED }

/** Freeze §9: aggregates of observed counts are OBSERVED; comparisons over them are INFERRED, capped at MEDIUM. */
enum class Confidence { LOW, MEDIUM, HIGH }

/** Freeze §10. Anything but COVERED is never quiet, never absent, never zero. */
enum class CoverageState {
    COVERED, NOT_OBSERVED, NOT_PERMITTED, SOURCE_UNAVAILABLE, DELAYED, UNKNOWN;

    companion object {
        /** Reporting precedence when several states describe one moment (Freeze §10): the first listed wins; COVERED only when none applies. */
        val PRECEDENCE = listOf(NOT_PERMITTED, SOURCE_UNAVAILABLE, NOT_OBSERVED, DELAYED, UNKNOWN)

        fun reported(states: Collection<CoverageState>): CoverageState =
            PRECEDENCE.firstOrNull { it in states } ?: if (COVERED in states) COVERED else UNKNOWN
    }
}

/** A record's life in the layer. Tombstones are durable and applied before any linking (Freeze §28.5). */
enum class Lifecycle { ACTIVE, SUPERSEDED, TOMBSTONED }

/** Contract V4 data classes, carried so a record is never handled more loosely than its source. */
enum class Sensitivity { B_CONTENT_FREE, U_USER_CONTENT }

/**
 * The retention authority a record inherits (owner D2, D5): it is removed no later than its source.
 * Ceilings are Contract V4's; [days] is resolved at run time where the user chooses it.
 */
enum class RetentionClass {
    /** Notification content: the user's 1/3/7/30 days (V4 Decision 5). */
    NOTIFICATION_CONTENT,
    /** `event_ledger`: 90 days. */
    EVENT_LEDGER,
    /** Usage sessions: 14 days. */
    USAGE_SESSIONS,
    /** User-created/confirmed Moments: until the user deletes them. */
    USER_CONTENT,
}

/** Link types: DERIVED_FROM only in Phase 2 (Freeze §8). */
enum class LinkType { DERIVED_FROM }

enum class LinkState { LIVE, UNAVAILABLE }

/** A 60-minute evidence window (P12). [offsetMinutes] is the local UTC offset at the window start (Freeze §27: stored offsets). */
data class Window(val start: Long, val end: Long, val offsetMinutes: Int)

/**
 * One evidence record (Freeze §13 field list). [summary] is a closed, content-free key/value map validated by
 * [EvidenceSchema]; no text, titles, names, amounts or counterparties can be represented in it.
 */
data class EvidenceRecord(
    val id: String,
    val schemaVersion: Int,
    val domain: Domain,
    val type: EvidenceType,
    /** The authoritative source reference (an app package, a ledger id, a moment id), never a person. */
    val subjectRef: String,
    val start: Long,
    val end: Long,
    val offsetMinutes: Int,
    val observedAt: Long,
    val confidence: Confidence,
    val provenance: Provenance,
    val sourceKind: SourceKind?,
    /** Where it came from in the domain store: table + key(s), content-free. */
    val basisRefs: List<String>,
    val consentScope: String,
    val sensitivity: Sensitivity,
    val retention: RetentionClass,
    /** When the source authority ends (null: user content, until deleted). */
    val expiresAt: Long?,
    val summary: Map<String, Long>,
)

/** A content-free coverage interval for one domain and source (Freeze §10), retained no longer than its source (owner D2). */
data class CoverageInterval(
    val domain: Domain,
    val source: String,
    val start: Long,
    val end: Long,
    val state: CoverageState,
    val reason: String,
    val retention: RetentionClass,
)
