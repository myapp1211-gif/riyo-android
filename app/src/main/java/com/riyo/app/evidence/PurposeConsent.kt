package com.riyo.app.evidence

/**
 * M1 (docs/M1_CLOUD_READY_SEMANTICS.md): purpose-bound consent, the local foundation only. Riyo Core owns it.
 *
 * Purposes are distinct: one consent never implies another (a sync consent is not a backup consent, and neither is an
 * analytics consent). No purpose is active today: there is no account, no network and no contract for any of them, so
 * [allows] is false for everything until a contract for that purpose is approved and wired here.
 */
object PurposeConsent {
    enum class Purpose { SYNC, BACKUP, ANALYTICS, AI_PROCESSING, SUPPORT_DIAGNOSTICS }

    /** One stored consent (mirrors `purpose_consents`). */
    data class Record(val purpose: Purpose, val dataClass: String, val scope: String, val grantedAt: Long, val noticeVersion: Int, val revokedAt: Long?)

    /** Purposes for which a contract exists. None. */
    val ACTIVE: Set<Purpose> = emptySet()

    /**
     * Whether [records] grant [purpose] for this tier and scope: only an exact, unrevoked record for that same purpose
     * counts, and only for a purpose in [ACTIVE]. Never inferred from another purpose.
     */
    fun allows(records: List<Record>, purpose: Purpose, dataClass: String, scope: String): Boolean =
        purpose in ACTIVE && records.any { it.purpose == purpose && it.dataClass == dataClass && it.scope == scope && it.revokedAt == null }
}
