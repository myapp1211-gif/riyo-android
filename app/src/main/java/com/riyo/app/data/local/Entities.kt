package com.riyo.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One captured notification plus Riyo's interpretation of it.
 * Enums are stored as their names (plain TEXT) to keep migrations trivial.
 */
@Entity(
    tableName = "notifications",
    indices = [Index("postedAt"), Index("category"), Index("packageName"), Index("sbnKey"), Index("attentionState")],
)
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sbnKey: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val subText: String?,
    val sender: String?,
    val isGroupConversation: Boolean,
    val androidCategory: String?,
    val appCategoryHint: Int,
    val postedAt: Long,
    val category: String,
    val categoryConfidence: Float,
    val priorityScore: Int,
    val priorityLevel: String,
    /** Newline-separated explanation lines from the priority engine. */
    val scoreReasons: String,
    val contentHash: Int,
    val recentFromSameApp: Int,
    val isRead: Boolean = false,
    /**
     * Legacy (v0.1–v0.2). It meant "handled", "not important" and "archived" at once.
     * MIGRATION_2_3 turns it into [attentionState] and clears it; nothing reads or writes it since.
     * Kept only because dropping a column in SQLite means rebuilding the table.
     */
    val isArchived: Boolean = false,
    val isPinned: Boolean = false,
    val feedback: Int = 0,
    val removedFromShade: Boolean = false,
    val isDemo: Boolean = false,

    // ---- v2: Notification → Event (all nullable: most notifications are not events) ----
    val eventType: String? = null,
    val eventTitle: String? = null,
    val eventAmount: Double? = null,
    val eventDueAt: Long? = null,
    val eventCounterparty: String? = null,
    val eventAction: String? = null,
    /** Extractor version that produced the event fields; older rows are re-extracted. */
    @ColumnInfo(defaultValue = "0") val eventVersion: Int = 0,

    // ---- v2: how the user reacted in the system shade (0 none, 1 opened, 2 dismissed) ----
    @ColumnInfo(defaultValue = "0") val shadeReaction: Int = 0,
    val reactedAt: Long? = null,

    // ---- v3: attention lifecycle (AttentionState name; EXPIRED is never stored) ----
    @ColumnInfo(defaultValue = "OPEN") val attentionState: String = "OPEN",
    val stateChangedAt: Long? = null,

    // ---- v3: structured Reason codes behind the score (comma-separated names) ----
    @ColumnInfo(defaultValue = "") val reasonCodes: String = "",

    // ---- v3: two-layer Space. `category` is the effective Space; this is what the classifier said. ----
    @ColumnInfo(defaultValue = "") val systemCategory: String = "",
    /** CategorySource name: SYSTEM, RULE (a Move-to-Space rule) or OVERRIDE (moved by hand). */
    @ColumnInfo(defaultValue = "SYSTEM") val categorySource: String = "SYSTEM",

    // ---- v4: the user's per-item Space choice, kept apart from the derived effective Space so a
    // disabled custom Space can be re-enabled without losing where the user put things. ----
    val overrideSpace: String? = null,

    // ---- v5: attention mode when it arrived, and whether that mode held it back (quiet or later).
    // Used for "While you were in Focus" and "waiting quietly"; the stored priority is unaffected. ----
    /** Contract v4 Decision 1: 0 never relayed, 1 in a relay bundle, 3 a relay alert, 2 relay removed (never re-posted for this instance). */
    @ColumnInfo(defaultValue = "0") val relayState: Int = 0,
    /** Contract v4 Decision 4: the attention instance this row belongs to (the id of its first row); null = its own, or none (promotional). */
    val instanceId: Long? = null,
    /** Contract v4 Decision 4: how its instance ended by itself ([com.riyo.app.domain.engine.InstanceEnd] ordinal): superseded or event settled. */
    val instanceEnd: Int? = null,
    @ColumnInfo(defaultValue = "NORMAL") val modeAtArrival: String = "NORMAL",
    @ColumnInfo(defaultValue = "0") val heldByMode: Boolean = false,

    // ---- v7: the user's own label for the accuracy check ("this should have been NOW / Today /
    // Later / Quiet"). Null = not labelled. A label, never content. ----
    val expectedLabel: String? = null,
)

/**
 * v7: "Remind me at 4 PM" (REMIND) or "Snooze until tomorrow" (SNOOZE) for one notification.
 * A treatment of the attention item, not a lifecycle state. Shown inside Riyo when due; posting a
 * phone notification for it is Phase 3.
 */
@Entity(tableName = "reminders", indices = [Index("notificationId"), Index(value = ["uid"], unique = true)])
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notificationId: Long,
    /** The event thread, so the reminder follows newer updates of the same ride / parcel / trip. */
    val threadKey: String?,
    val remindAt: Long,
    val createdAt: Long,
    val kind: String,
    val cancelled: Boolean = false,
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/** v7: one change to the user's rules, for "Recent changes" and undo. Copies the rule's fields. */
@Entity(tableName = "rule_log")
data class RuleLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    /** ADDED or REMOVED. */
    val change: String,
    val ruleId: Long,
    val scope: String,
    val action: String,
    val packageName: String?,
    val sender: String?,
    val category: String?,
    val label: String,
    val targetSpace: String?,
    val origin: String,
    val undone: Boolean = false,
)

/** v4: a Space the user created. Default Spaces are not stored here; they stay the Category enum. */
@Entity(tableName = "spaces")
data class SpaceEntity(
    /** "custom:<uuid>", stable forever. */
    @PrimaryKey val id: String,
    val name: String,
    val icon: String,
    val accent: String,
    val sortOrder: Int,
    val enabled: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "rules", indices = [Index(value = ["uid"], unique = true)])
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scope: String,
    val action: String,
    val packageName: String?,
    val sender: String?,
    val category: String?,
    val label: String,
    val createdAt: Long,
    /** v3: destination Space for MOVE_TO_SPACE rules. */
    val targetSpace: String? = null,
    /** v3: USER (made directly) or LEARNED (accepted from a "you keep moving this" suggestion). */
    @ColumnInfo(defaultValue = "USER") val origin: String = "USER",
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/**
 * v3: per-day counters for real-device validation. Numbers only: no package names, titles or
 * text, so it can be kept longer than notifications (90 days) without keeping any content.
 */
@Entity(tableName = "daily_stats")
data class DailyStatsEntity(
    /** yyyy-MM-dd, local time. */
    @PrimaryKey val day: String,
    /** Stored by Riyo. */
    @ColumnInfo(defaultValue = "0") val captured: Int = 0,
    /** Not stored because of a privacy choice ("Don't collect" for that app). */
    @ColumnInfo(defaultValue = "0") val ignoredByPolicy: Int = 0,
    /** Not stored because the listener skips it (ongoing, group summary, media/progress/system, empty). */
    @ColumnInfo(defaultValue = "0") val filteredAtSource: Int = 0,
    /** Re-posts of an already stored notification (same key, same content), grouped into one item. */
    @ColumnInfo(defaultValue = "0") val grouped: Int = 0,
    // ---- v5: attention modes (numbers only) ----
    @ColumnInfo(defaultValue = "0") val modeChanges: Int = 0,
    /** Arrived while a mode kept it quiet or for later. */
    @ColumnInfo(defaultValue = "0") val quietedByMode: Int = 0,
    /** Arrived in a non-Normal mode but surfaced anyway (safety, time-sensitive, your pin or rule). */
    @ColumnInfo(defaultValue = "0") val surfacedDespiteMode: Int = 0,
    /** You pinned or marked useful something a mode had held back. */
    @ColumnInfo(defaultValue = "0") val overridesAfterMode: Int = 0,
)

/**
 * v29, capture S4 (owner rulings OWNER-CAPTURE-RULINGS-2 (6), OWNER-CAPTURE-S1S4-ANSWERS): per-day counts of the
 * notifications the listener did not store, by class. Numbers and the day only: no package, key, title or text. Contract
 * V4 class B, 90 days like [DailyStatsEntity] and pruned with it. Every post is counted. By design there is no column for
 * Riyo's own notifications (never counted), for capture pause (counts nothing) or for "Don't collect" (that stays
 * `daily_stats.ignoredByPolicy`).
 */
@Entity(tableName = "capture_class_days")
data class CaptureClassDayEntity(
    /** yyyy-MM-dd, local time. */
    @PrimaryKey val day: String,
    /** An item the event extractor recognised as an order, trip, ride or delivery: counted here; stored separately once S2 lands. */
    @ColumnInfo(defaultValue = "0") val keepLive: Int = 0,
    /** Any other ongoing item. */
    @ColumnInfo(defaultValue = "0") val ongoingUnclassified: Int = 0,
    @ColumnInfo(defaultValue = "0") val groupSummary: Int = 0,
    @ColumnInfo(defaultValue = "0") val media: Int = 0,
    @ColumnInfo(defaultValue = "0") val progress: Int = 0,
    /** Foreground-service and system items. */
    @ColumnInfo(defaultValue = "0") val serviceSystem: Int = 0,
    /** No title and no text. */
    @ColumnInfo(defaultValue = "0") val empty: Int = 0,
)

/**
 * v3: how often the user moved an app's (or sender's) notifications to a Space by hand.
 * After a few consistent moves Riyo *asks* whether to make it a rule; it never does so silently.
 */
@Entity(tableName = "corrections", primaryKeys = ["packageName", "sender", "toSpace"])
data class CorrectionEntity(
    val packageName: String,
    /** "" = app level. */
    val sender: String,
    val toSpace: String,
    val appName: String,
    val count: Int = 0,
    /** The user said "Not now" to the suggestion; don't ask again for this pair. */
    val declined: Boolean = false,
    val updatedAt: Long = 0,
)

/**
 * Local learning memory: how the user treats an app (sender = ""), a specific sender, or (2C V2) a
 * group conversation (sender = "conv:<name>", see `Conversation.behaviorKey`). Counts only.
 */
@Entity(tableName = "behavior", primaryKeys = ["packageName", "sender"])
data class BehaviorEntity(
    val packageName: String,
    val sender: String,
    val appName: String,
    val posted: Int = 0,
    val opened: Int = 0,
    val dismissed: Int = 0,
    val useful: Int = 0,
    val notUseful: Int = 0,
    val updatedAt: Long = 0,
    /** v3: items marked ✓ Handled. Contract v4 Decision 3: a count only; it teaches nothing. */
    @ColumnInfo(defaultValue = "0") val handled: Int = 0,
    /**
     * v6: the answer to "Treat <person/conversation> as important?". 0 = not asked, 1 = yes (a
     * LEARNED Prioritize rule was created), 2 = no (don't ask again). Only a yes creates a rule.
     */
    @ColumnInfo(defaultValue = "0") val suggestion: Int = 0,
    /** Contract v4 Decision 3: items pinned (Pin = +2, separate from 👍 = +3). */
    @ColumnInfo(defaultValue = "0") val pinned: Int = 0,
)

// ---- v8 (Phase 3A, Behaviour): measured phone use. Package names and timestamps only, never content.

/**
 * A normalized usage record: an app session (kind APP) or an unlock marker (kind UNLOCK, start = end).
 * Kept 14 days (for same-time-of-day baselines and Phase 3B correlation), then deleted.
 */
@Entity(tableName = "usage_sessions", indices = [Index("start")])
data class UsageSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val start: Long,
    val end: Long,
    val kind: String,
)

/** One measured day (local date, yyyy-MM-dd). Kept 180 days. */
@Entity(tableName = "usage_days")
data class UsageDayEntity(
    @PrimaryKey val day: String,
    val screenTimeMs: Long,
    val sessions: Int,
    val unlocks: Int,
    /** When measurement of this day actually begins (after midnight = a partial day). */
    val measuredFrom: Long,
    /** Measured from midnight to midnight: may be used in "your usual". */
    val complete: Boolean,
    val updatedAt: Long,
)

/** Per app, per day: time in the foreground and sessions started. Kept 180 days. */
@Entity(tableName = "usage_app_days", primaryKeys = ["day", "packageName"])
data class UsageAppDayEntity(
    val day: String,
    val packageName: String,
    val foregroundMs: Long,
    val sessions: Int,
)

/**
 * Phase 3B: one measured day's behaviour, rolled up once (numbers and 24-slot hour vectors as
 * comma-separated integers). No notification content; `repeatedApps` ("pkg=runs;…") is the only
 * per-app field. Kept like `usage_days`. Nullable = not measured that day (never a fake zero).
 */
@Entity(tableName = "behaviour_days")
data class BehaviourDayEntity(
    @PrimaryKey val day: String,
    val unlocks: Int,
    val checks: Int?,
    val quickChecks: Int?,
    val returnedSoon: Int?,
    val switches: Int,
    val backAndForth: Int,
    val highSwitchHours: Int,
    val longestMs: Long,
    val longestHour: Int?,
    val repeatedRuns: Int,
    val repeatedSessions: Int,
    val repeatedApps: String,
    val bursts: Int?,
    val burstNotifications: Int?,
    val linked: Int?,
    val respondedBursts: Int?,
    val lateNightMs: Long,
    val focusMs: Long?,
    val focusChecks: Int?,
    val focusSwitches: Int?,
    val focusLinked: Int?,
    val hourScreenMin: String,
    val hourUnlocks: String,
    val hourChecks: String,
    val hourShort: String,
    val hourSwitches: String,
    val hourLinked: String?,
    val hourBursts: String?,
    val updatedAt: Long,
    /** Phase 3C: notifications opened from the shade that day (exact); null = not measured. */
    val tapped: Int? = null,
)

/** Phase 3C: a goal the user set. A measurable metric (encoded `MetricSpec`) and a target; numbers only. */
@Entity(tableName = "behaviour_goals", indices = [Index(value = ["uid"], unique = true)])
data class BehaviourGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val metric: String,
    val baseline: Double?,
    val baselineLow: Double?,
    val baselineHigh: Double?,
    val baselineDays: Int,
    val target: Double,
    val startDay: String,
    val endDay: String?,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/**
 * Phase 3C: an experiment the user approved (or a proposal awaiting approval). Stores the plan, the
 * baseline, and, once over, the frozen result and the user's own feedback. Numbers, windows and at
 * most a package name: never notification content.
 */
@Entity(tableName = "behaviour_experiments", indices = [Index(value = ["uid"], unique = true)])
data class BehaviourExperimentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long?,
    val type: String,
    val title: String,
    val hypothesis: String,
    val intervention: String,
    val metric: String,
    val target: Double?,
    val durationDays: Int,
    val startDay: String,
    val status: String,
    val baseline: Double?,
    val baselineLow: Double?,
    val baselineHigh: Double?,
    val baselineDays: Int,
    val baselineScreenMin: Double?,
    val approvedAt: Long?,
    val resultValue: Double?,
    val resultDays: Int?,
    val resultScreenMin: Double?,
    val resultConfidence: String?,
    val feedback: String?,
    val ease: String?,
    val keep: Boolean?,
    val timeUse: String?,
    val heldCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/**
 * Phase 5A: one real-world event (parcel, ride, trip, payment, meeting) that outlives notification
 * retention. Content-free: kind, stage, app and times only; [memberIds] are notification ids.
 */
@Entity(tableName = "event_ledger", indices = [Index("updatedAt")])
data class LedgerEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val stage: String,
    val packageName: String,
    val appName: String,
    val startedAt: Long,
    val updatedAt: Long,
    val updates: Int,
    val done: Boolean,
    val memberIds: String,
)

/** Phase 5A: per source per day, how many notifications came and the explicit feedback on them (Contract v4 Decision 8). Counts only. */
@Entity(tableName = "source_days", primaryKeys = ["day", "source"])
data class SourceDayEntity(
    val day: String,
    val source: String,
    val packageName: String,
    val appName: String,
    val label: String,
    val isPerson: Boolean,
    val received: Int,
    /** Explicit positives only: 👍 or Pin. */
    val mattered: Int,
    val updatedAt: Long,
    /** Explicit negatives only: Not important or 👎. */
    @ColumnInfo(defaultValue = "0") val notImportant: Int = 0,
)

/** Life Tree: one aggregated day (no content). Kept as long as Behaviour history. */
@Entity(tableName = "life_days")
data class LifeDayEntity(
    @PrimaryKey val day: String,
    val coverage: Float,
    val screenMs: Long?, val unlocks: Int?, val checks: Int?, val switches: Int?, val repeatedRuns: Int?,
    val longestFocusMs: Long?, val focusStretches: Int?, val lateNightMs: Long?, val firstUseMin: Int?, val lastUseMin: Int?,
    val restStart: Long?, val restEnd: Long?, val restMs: Long?, val awayMs: Long?, val longestAwayMs: Long?,
    /** "WORK=60,RELATIONSHIPS=40" */
    val domainMinutes: String,
    val notifSurfaced: Int?, val notifHeld: Int?, val steps: Int?, val activeMin: Int?,
    /** 24 comma-separated minutes, or null. */
    val hourScreenMin: String?,
    val focusModeMs: Long?,
    val updatedAt: Long,
    // ---- v15: Health Connect (only with permission): a real sleep record, and exercise minutes ----
    @ColumnInfo(defaultValue = "0") val restMeasured: Boolean = false,
    val exerciseMin: Int? = null,
)

/** Life Tree: the cached daily LifeState (for slow parts, seasons, leaves and growth rings). */
@Entity(tableName = "life_snapshots")
data class LifeSnapshotEntity(
    @PrimaryKey val day: String,
    val version: Int,
    val mood: String,
    val root: Float?, val trunk: Float?, val water: Float?,
    /** "WORK=GROWING,REST=STABLE" */
    val branches: String,
    val leaf: String?, val season: String?, val seasonSince: String?, val seasonCandidate: String?, val candidateSince: String?,
    val atmosphere: String, val atmosphereIntensity: Float,
    val confidence: String, val completeness: String, val evidenceCount: Int,
    val growth: Float, val soil: Float, val returnedMin: Int?,
)

/** Life Tree: recognition (no points): the latest level of each, with its evidence sentence. */
@Entity(tableName = "life_recognitions")
data class LifeRecognitionEntity(
    @PrimaryKey val kind: String,
    val level: String,
    val since: String,
    val evidence: String,
    val days: Int,
    val updatedAt: Long,
)

/** Optional steps (only with the user's permission): per local hour, counts only. */
@Entity(tableName = "step_hours")
data class StepHourEntity(
    @PrimaryKey val hour: Long,
    val steps: Int,
)

/**
 * Riyo Core People Directory: someone the user confirmed is in their life. Never a phone number, an email, a contact ID
 * or a notification sender (RIO contract v2.0 #40; DB v23). Gate 7A (DB v27): no fixed relationship type, no "important",
 * no "confidence"; relationship meaning lives in RIO.
 */
@Entity(tableName = "people", indices = [Index(value = ["uid"], unique = true)])
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Legacy free-text label (pre-RIO); kept as stored and still read; no new value is written (owner Q5). */
    val label: String?,
    /** Legacy note; moves into RIO context only when the user chooses "Use as context". */
    val note: String?,
    /** Core provenance (USER / CONTACTS / SEEN). */
    val source: String,
    /** Core Home privacy (NORMAL / DISCREET). */
    val privacy: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
    // Gate 3, Riyo Core People Directory (RIO contract v2.0 #40): visibility and lifecycle. Sealed (PENDING_DELETION)
    // people are read only by Core's purge.
    @androidx.room.ColumnInfo(defaultValue = "0") val hidden: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "ACTIVE") val lifecycle: String = "ACTIVE",
    val deletedAt: Long? = null,
    val purgeAt: Long? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val purgeAttempts: Int = 0,
)

/**
 * Gate 3, RIO (RIO contract v2.0 A6): one person's user-authored relationship context, keyed by the Core Person's
 * portable uid. No row = relationship context REMOVED / never set (suggestions UNSET = OFF). Riyo never writes it on its own.
 */
@Entity(tableName = "relationship_context")
data class RelationshipContextEntity(
    @PrimaryKey val personUid: String,
    val label: String?,
    val contextNote: String?,
    val season: String?,
    val seasonSetAt: Long?,
    /** ON / PAUSED / OFF; null = UNSET. */
    val suggestions: String?,
    /** PAUSED until this local date (ISO); null = until changed. */
    val pausedUntilDay: String?,
    val updatedAt: Long,
    /**
     * Signed RIO Amendment B, labels part (B1 3, B2 b; storage S1 by the owner's G1-Q2; DB v31): personal labels 2 and 3, in
     * the order added after [label] (label 1). Stored without a gap. Removed with the row, so with the person (signed second
     * purge amendment clause (3): D2 step (6)).
     */
    val label2: String? = null,
    val label3: String? = null,
)

/** Life 4A: a date that matters (birthday, anniversary, remembrance...). The year only when known. */
@Entity(tableName = "life_moments", indices = [Index("personId"), Index(value = ["uid"], unique = true)])
data class LifeMomentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long?,
    val kind: String,
    val title: String?,
    val month: Int,
    val day: Int,
    val year: Int?,
    val recurring: Boolean,
    val source: String,
    val confidence: String,
    val confirmedAt: Long,
    val remind: Boolean,
    val handledFor: String?,
    val snoozedUntil: Long?,
    val expiresAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/**
 * Lio: a possible real-life moment. Open candidates carry their evidence (kinds, times, a merchant
 * label; never an amount or a calendar title). Closed ones keep only place and time, so routines and
 * novelty can be learned, and are deleted after 90 days.
 */
@Entity(tableName = "lio_candidates", indices = [Index(value = ["key"], unique = true), Index("state")])
data class LioCandidateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val start: Long,
    val end: Long,
    val placeKey: String,
    val placeLabel: String,
    val category: String,
    val guess: String?,
    val strength: String,
    val reasons: String,
    val evidence: String,
    val state: String,
    val returnAfterDays: Int?,
    val returnNote: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val expiresAt: Long,
)

/** Lio: a confirmed experience. What happened and how it felt; provenance as kinds of evidence only. */
@Entity(tableName = "lio_memories", indices = [Index(value = ["uid"], unique = true)])
data class LioMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val start: Long,
    val end: Long,
    val placeKey: String?,
    val placeLabel: String?,
    val experienceType: String,
    val category: String?,
    val valueTags: String,
    val rating: String?,
    val repeatIntent: String?,
    val notes: String?,
    val evidenceSummary: String,
    val confirmationSource: String,
    val phoneActiveMin: Int?,
    val unlocks: Int?,
    val createdAt: Long,
    val updatedAt: Long,
    /** v16: what a moment you logged meant (MomentMeaning name); null for answered questions. */
    @androidx.room.ColumnInfo(defaultValue = "NULL") val meaning: String? = null,
    /** v19 (2B-lite): your optional title (user content; never analysed, never in evidence). */
    @androidx.room.ColumnInfo(defaultValue = "NULL") val title: String? = null,
    /** v19: UTC offset (minutes) at the occurred time [start]; [createdAt] stays the recording time. */
    @androidx.room.ColumnInfo(defaultValue = "NULL") val occurredOffsetMinutes: Int? = null,
    /** v19: RECORDED_NOW or USER_ENTERED; null = Riyo's suggested time, or a moment from before v19. */
    @androidx.room.ColumnInfo(defaultValue = "NULL") val timeSource: String? = null,
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/**
 * 2B-lite (B5): your own Place / Activity label, a plain tag kept until you delete it. [textKey] (trimmed, lower case)
 * makes typing the same text again reuse it; there is no other matching.
 */
@Entity(tableName = "user_labels", indices = [androidx.room.Index(value = ["kind", "textKey"], unique = true), androidx.room.Index(value = ["uid"], unique = true)])
data class UserLabelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val text: String,
    val textKey: String,
    val createdAt: Long,
    val lastUsedAt: Long,
    /** M1 (docs/M1_CLOUD_READY_SEMANTICS.md): a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/** 2B-lite (owner E): at most one label of each kind per Moment. Removed with the Moment or the label (repository). */
@Entity(tableName = "moment_labels", primaryKeys = ["memoryId", "kind"], indices = [androidx.room.Index("labelId")])
data class MomentLabelEntity(
    val memoryId: Long,
    val kind: String,
    val labelId: Long,
)

/** Contract v4 (Decision 9): the listener's last confirmed sign of life (single row, id 1). Content-free. */
@Entity(tableName = "liveness")
data class LivenessEntity(
    @PrimaryKey val id: Int = 1,
    val lastAliveAt: Long,
    val connected: Boolean,
    val updatedAt: Long,
)

/** Contract v4 (Decision 9): an unobserved interval. Content-free: times, a reason code, and what was shown. */
@Entity(tableName = "blind_periods", indices = [Index("start")])
data class BlindPeriodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val start: Long,
    val end: Long?,
    val reason: String,
    val notified: Boolean = false,
    val noticeSeen: Boolean = false,
    val noticeDismissed: Boolean = false,
    val suppressed: Boolean = false,
)

/**
 * Gate 4, Lio (RIO contract v2.0 A14): "this Moment involved this person", chosen by the user only (never by reading the
 * Moment's words). Lio owns the link; the person is the Core Person by uid. Never in evidence, Tio or the Mirror.
 */
@Entity(tableName = "moment_people", primaryKeys = ["memoryId", "personUid"], indices = [Index("personUid")])
data class MomentPersonEntity(val memoryId: Long, val personUid: String)

/*
 * Signed Lio Stage 1A R7 (DB v32, section 3.2): the four Stage 1A tables. Each refers to a Moment by its random uid only; none
 * holds a Moment's words, labels, place, a person, a time of use, a count or a rank. Clean-up is the repository's, in the same
 * transaction as the deletion that needs it (no SQL foreign key, as everywhere in Riyo). Class A, tier T3 (DataInventory).
 */

/** Your star on a Moment (W-N07). A mark only: it never changes any order (EB-Q7b). */
@Entity(tableName = "memory_star")
data class MemoryStarEntity(@PrimaryKey val memoryUid: String)

/** A Moment you left out of one book; [bookKey] is that period as ISO local dates, start inclusive, end exclusive (R02). */
@Entity(tableName = "book_exclusion", primaryKeys = ["bookKey", "memoryUid"])
data class BookExclusionEntity(val bookKey: String, val memoryUid: String)

/** One of your collections: your own name for it and your order (PC-Q6a). No count, no "added at", no "last opened". */
@Entity(tableName = "collection", indices = [Index(value = ["uid"], unique = true)])
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** M1: a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers, "LATER"). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val position: Int,
    val createdAt: Long,
)

/** A Moment in a collection, by the Moment's uid (PC-Q1 architecture). No `addedAt`. */
@Entity(tableName = "collection_member", primaryKeys = ["collectionId", "memoryUid"])
data class CollectionMemberEntity(val collectionId: Long, val memoryUid: String)

/**
 * Gate 4, RIO (contract A8): a Relationship Intention in your own words ("More Sunday calls"). Not a task, goal, reminder,
 * streak or score: Riyo never analyses it or infers whether it happened.
 */
@Entity(tableName = "relationship_intentions", indices = [Index(value = ["uid"], unique = true)])
data class RelationshipIntentionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    /** ACTIVE / ARCHIVED, changed by you only. */
    val status: String,
    val createdAt: Long,
    val editedAt: Long,
    /** M1: a random, content-free global ID (UUID v4), never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/** Gate 4, RIO: which people an Intention is about (one or more). */
@Entity(tableName = "intention_people", primaryKeys = ["intentionId", "personUid"], indices = [Index("personUid")])
data class IntentionPersonEntity(val intentionId: Long, val personUid: String)

/**
 * Gate 5, RIO Rituals (docs/RIO_RITUALS_CONTRACT.md; "Anchor" is the code name only): a recurring part of a relationship,
 * in your words. Passive relationship context, never a task: there is no field for done, kept, missed, count, streak, due,
 * reminder, time of day or anything Riyo could keep score with. The next occurrence is computed when shown, never stored.
 */
@Entity(tableName = "relationship_anchors", indices = [Index(value = ["uid"], unique = true)])
data class AnchorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Your words, at most 140 characters, shown literally. */
    val text: String,
    /** NONE ("now and then") / WEEKLY / MONTHLY / YEARLY. */
    val rhythm: String,
    /** WEEKLY: ISO day of week, 1 = Monday … 7 = Sunday. */
    val weekday: Int?,
    /** MONTHLY: 1–31 (31 = the month's last day when shorter); null = some time each month. */
    val dayOfMonth: Int?,
    /** YEARLY, unless [lifeMomentUid] is set. */
    val month: Int?,
    val day: Int?,
    /** YEARLY: a reference to a Lio remembered date (never a copy). Cleared when that date is deleted. */
    val lifeMomentUid: String?,
    @androidx.room.ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    val createdAt: Long,
    val editedAt: Long,
    /** M1: a random, content-free global ID (UUID v4), never changed (IdentityTriggers). */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
)

/** Gate 5, RIO: which people a Ritual is about (always at least one). */
@Entity(tableName = "anchor_people", primaryKeys = ["anchorId", "personUid"], indices = [Index("personUid")])
data class AnchorPersonEntity(val anchorId: Long, val personUid: String)

/**
 * P3-G1, RIO Relationship Suggestions (docs/phase3/RIO_RELATIONSHIP_SUGGESTIONS_CONTRACT.md §11.2): the only stored part of
 * a suggestion is your own choice to hold one back. A suggestion itself is never stored. Keyed by the Core Person uid and
 * the Intention uid; one row per kind. NOT_NOW holds a local date (dismissal day + 7, on-date convention P3-D67) and is
 * physically removed once that date is reached; NOT_FROM_THIS stays until you undo it or its person, Intention or
 * relationship context goes. No count, last-shown, outcome, score or any other tracking field exists, by design.
 */
@Entity(tableName = "relationship_suggestion_suppressions", primaryKeys = ["personUid", "intentionUid", "kind"],
    indices = [Index("intentionUid")])
data class RelationshipSuggestionSuppressionEntity(
    val personUid: String,
    val intentionUid: String,
    /** NOT_NOW or NOT_FROM_THIS. */
    val kind: String,
    /** NOT_NOW only: the local date (ISO yyyy-MM-dd) from which the suggestion may return. */
    val untilLocalDate: String?,
    val createdAt: Long,
)

/**
 * Signed RIO Amendment A (1), (3), (9): a circle you made. Your name for it and, only if you moved it, its place in the RIO Circle
 * picture (1..6; a layout choice only, never an order or meaning). No count, rank, order, priority, weight or time-of-use field.
 */
@Entity(tableName = "rio_circles", indices = [Index(value = ["uid"], unique = true), Index(value = ["place"], unique = true)])
data class RioCircleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /**
     * M1: a random, content-free global ID (UUID v4), given at creation and never changed (IdentityTriggers, "LATER"). It is the
     * stable key that memberships point at, not a sync step: circles are class A, device only, never a sync candidate (C-Q11).
     */
    @androidx.room.ColumnInfo(defaultValue = "") val uid: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    /** Null until you move the circle; then 1..6. Unique, so two circles never share a place. */
    val place: Int? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Signed A (1), (5): one person in one circle, by the circle's uid and the Core Person's uid (RDC:160-161). No addedAt. */
@Entity(tableName = "rio_circle_members", primaryKeys = ["circleUid", "personUid"], indices = [Index("personUid")])
data class RioCircleMemberEntity(val circleUid: String, val personUid: String)
