package com.riyo.app.evidence

/**
 * The consent registry's scopes and defaults (Freeze §11; owner D1, OD-F8). Pure policy; the stored registry lives in
 * `consent_registry`.
 *
 * - Collection: Dio is core (on); Fio is on unless the user revokes it (Usage access decides coverage, not consent); Lio Moments need no consent (user-created).
 * - Location: **non-grantable** in Phase 2 (owner D1). No call can grant it.
 * - Bridges (cross-domain sharing): every one is OFF by default (OD-F8) and none is read in 2A.
 * - Every read of the layer passes a consent check at read time (Freeze §8).
 */
object Consent {
    const val COLLECT_DIO = "COLLECT:DIO"
    const val COLLECT_FIO = "COLLECT:FIO"
    const val COLLECT_LIO = "COLLECT:LIO"
    const val COLLECT_LOCATION = "COLLECT:LOCATION"

    /** A bridge scope: source domain → destination, for one purpose. */
    fun bridge(from: Domain, to: String, purpose: String) = "BRIDGE:${from.name}->$to:$purpose"

    /** Scopes that can never be granted in Phase 2. */
    val NON_GRANTABLE = setOf(COLLECT_LOCATION)

    data class Entry(val scope: String, val granted: Boolean, val grantable: Boolean, val updatedAt: Long)

    /**
     * The registry as it starts on a fresh install or after Erase Everything. It holds the user's choice only; Android
     * permissions (notification / Usage access) are not consent records: they decide coverage (NOT_PERMITTED), and a
     * revocation recorded here is never undone by a permission being present.
     */
    fun defaults(now: Long): List<Entry> = listOf(
        Entry(COLLECT_DIO, granted = true, grantable = true, updatedAt = now),
        Entry(COLLECT_FIO, granted = true, grantable = true, updatedAt = now),
        Entry(COLLECT_LIO, granted = true, grantable = true, updatedAt = now),
        Entry(COLLECT_LOCATION, granted = false, grantable = false, updatedAt = now),
    )

    /** Whether a grant may be recorded. Location never; a bridge only through an explicit user action (none in 2A). */
    fun mayGrant(scope: String): Boolean = scope !in NON_GRANTABLE

    /** Read-time check: a record is readable only while its scope is granted. Unknown scopes (e.g. any bridge) are denied. */
    fun readable(scope: String, registry: Map<String, Entry>): Boolean = registry[scope]?.granted == true
}
