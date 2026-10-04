package com.riyo.app.evidence

import com.riyo.app.data.local.IdHash

/**
 * The allowlisted schema and deterministic opaque ids (Freeze §8, §13, §28.4).
 *
 * Content-free by construction: [EvidenceRecord.summary] holds numbers only, and only the keys listed per type here.
 * A record that carries anything else is rejected before it is stored.
 */
object EvidenceSchema {
    const val VERSION = 1
    /** Version of the derivation rules in [EvidenceProducers] and [CoverageRules]; part of every id and link identity. */
    const val RULE_VERSION = 1

    val SUMMARY_KEYS: Map<EvidenceType, Set<String>> = mapOf(
        // Dio: counts per package per window (Freeze §13): received / surfaced / kept quiet.
        EvidenceType.NOTIFICATION_SUMMARY to setOf("received", "surfaced", "keptQuiet"),
        // Dio: kind, stage and lifecycle state as registry ordinals; the interval is the record's start/end.
        EvidenceType.DIGITAL_EVENT_SUMMARY to setOf("kind", "stage", "done", "updates"),
        // Fio: aggregated counts per window (owner D6: hourly check counts; no per-check rows).
        EvidenceType.ATTENTION_WINDOW to setOf("foregroundMs", "sessions", "checks", "screenOnMs", "coverage"),
        // Fio: derived, only inside COVERED intervals; neutral fields only (owner D7).
        EvidenceType.QUIET_PERIOD to setOf("durationMs"),
        // Lio: a reference to the user's own Moment; its text is never copied or read (OD-F6).
        EvidenceType.LIFE_MOMENT to emptySet(),
        EvidenceType.PLACE_STAY to emptySet(),
    )

    /** Why a record would break the contract, or null when it is valid. */
    fun violation(r: EvidenceRecord): String? = when {
        !r.type.emittable -> "type ${r.type} has no emitter in Phase 2"
        r.type.domain != r.domain -> "type ${r.type} does not belong to ${r.domain}"
        r.domain == Domain.MIO -> "MIO is reserved"
        !SUMMARY_KEYS.getValue(r.type).containsAll(r.summary.keys) -> "summary keys outside the allowlist"
        r.end < r.start -> "interval ends before it starts"
        r.provenance == Provenance.CONFIRMED && r.sourceKind == null -> "CONFIRMED needs a source kind"
        r.provenance != Provenance.CONFIRMED && r.sourceKind != null -> "source kind only with CONFIRMED"
        r.retention == RetentionClass.USER_CONTENT && r.expiresAt != null -> "user content has no expiry"
        r.retention != RetentionClass.USER_CONTENT && r.expiresAt == null -> "source-derived evidence needs an expiry"
        r.subjectRef.isBlank() -> "missing subject reference"
        else -> null
    }

    /**
     * Opaque and deterministic: the same domain, type, subject and interval always give the same id, and nothing about
     * the subject can be read back from it (device-local salted HMAC, as Phase 1's per-sender keys).
     */
    fun id(type: EvidenceType, subjectRef: String, start: Long, end: Long): String =
        "ev:" + IdHash.of("$RULE_VERSION|${type.name}|$subjectRef|$start|$end").removePrefix("h:")

    /** Link identity = (rule, version, ordered evidence ids) (Freeze §28.4). */
    fun linkId(type: LinkType, from: String, to: List<String>): String =
        "ln:" + IdHash.of("$RULE_VERSION|${type.name}|$from|${to.sorted().joinToString(",")}").removePrefix("h:")

    /** A stable fingerprint of what a record says, to tell a real change (new version) from a replay (no-op). */
    fun fingerprint(r: EvidenceRecord): String = listOf(
        r.schemaVersion, r.domain, r.type, r.subjectRef, r.start, r.end, r.offsetMinutes, r.confidence, r.provenance, r.sourceKind,
        r.basisRefs.sorted(), r.consentScope, r.sensitivity, r.retention, r.summary.toSortedMap(),
    ).joinToString("|")
}
