package com.riyo.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Phase 2A tables (docs/PHASE2A_PLAN.md §13–14). All content-free; every row carries the retention class it inherits from
 * its authoritative source (owner D2, D5) and is physically removed no later than that source. Erase Everything clears
 * them with every other table (Contract V4 Decision 6, Freeze §30).
 */

/** Shared Life Event Layer: one version of one evidence record (append-only; a change writes a new version). */
@Entity(
    tableName = "evidence_items",
    primaryKeys = ["id", "version"],
    indices = [Index(value = ["lifecycle", "domain", "type", "start"]), Index(value = ["expiresAt"]), Index(value = ["subjectRef"])],
)
data class EvidenceItemEntity(
    val id: String,
    val version: Int,
    val schemaVersion: Int,
    val ruleVersion: Int,
    val domain: String,
    val type: String,
    val subjectRef: String,
    val start: Long,
    val end: Long,
    val offsetMinutes: Int,
    val observedAt: Long,
    val confidence: String,
    val provenance: String,
    val sourceKind: String?,
    /** Content-free references into the domain store, `;`-separated. */
    val basisRefs: String,
    val consentScope: String,
    val sensitivity: String,
    val retention: String,
    val expiresAt: Long?,
    /** Allowlisted numeric summary, `key=value;…` sorted by key. */
    val summary: String,
    val fingerprint: String,
    /** ACTIVE / SUPERSEDED / TOMBSTONED. */
    val lifecycle: String,
    val tombstoneReason: String?,
    val tombstonedAt: Long?,
    val createdAt: Long,
)

/** Coverage registry: one content-free interval for one domain and source (Freeze §10). */
@Entity(tableName = "coverage_intervals", indices = [Index(value = ["domain", "source", "start"]), Index(value = ["expiresAt"])])
data class CoverageIntervalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val source: String,
    val start: Long,
    val end: Long,
    val state: String,
    val reason: String,
    val retention: String,
    val expiresAt: Long?,
    val ruleVersion: Int,
    val computedAt: Long,
)

/**
 * Permission and consent state changes (Riyo Core). Phase 1 keeps no history of them, so this is their only record; the
 * coverage registry is rebuilt from it plus Phase 1's blind periods and usage measurements.
 */
@Entity(tableName = "coverage_transitions", indices = [Index(value = ["domain", "source", "at"]), Index(value = ["expiresAt"])])
data class CoverageTransitionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val source: String,
    val at: Long,
    val permitted: Boolean,
    val reason: String,
    val retention: String,
    val expiresAt: Long?,
)

/** `DERIVED_FROM` links only (Freeze §8). Identity = (rule, version, ordered evidence ids). */
@Entity(tableName = "evidence_links", indices = [Index(value = ["fromId"]), Index(value = ["state"])])
data class EvidenceLinkEntity(
    @PrimaryKey val id: String,
    val type: String,
    val ruleVersion: Int,
    val fromId: String,
    /** Ordered evidence ids, `;`-separated. */
    val toIds: String,
    val state: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Durable outbox (Freeze §28): written with the domain fact it publishes; deleted as soon as it is processed (owner D3). */
@Entity(tableName = "evidence_outbox", indices = [Index(value = ["nextAttemptAt"])])
data class EvidenceOutboxEntity(
    @PrimaryKey val workKey: String,
    val kind: String,
    val enqueuedAt: Long,
    val attempts: Int = 0,
    val nextAttemptAt: Long,
    /** A content-free error class, never a message with data in it. */
    val lastError: String? = null,
)

/** Consent registry (Freeze §11). */
@Entity(tableName = "consent_registry")
data class ConsentEntity(
    @PrimaryKey val scope: String,
    val granted: Boolean,
    val grantable: Boolean,
    val updatedAt: Long,
    val revokedAt: Long?,
)

/**
 * M1 (docs/M1_CLOUD_READY_SEMANTICS.md): one purpose-bound consent, kept apart from the collection scopes above so that
 * no existing behaviour changes and no existing consent is migrated into a purpose. Empty: no screen and no code writes it
 * until a contract for that purpose exists. [purpose] is a `PurposeConsent.Purpose`; [dataClass] a `DataInventory.Tier`;
 * [scope] what it covers (for example a table).
 */
@Entity(tableName = "purpose_consents", indices = [Index(value = ["purpose", "dataClass", "scope"])])
data class PurposeConsentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purpose: String,
    val dataClass: String,
    val scope: String,
    val grantedAt: Long,
    val noticeVersion: Int,
    val revokedAt: Long?,
)
