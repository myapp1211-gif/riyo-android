package com.riyo.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The Room version. PROVISIONAL on this branch: Room versions follow MERGE ORDER (owner decision via Master, 23 Oct): whichever
 * branch merges first takes the next number and the others renumber mechanically. RENUMBER PROCEDURE, all in one commit:
 * (1) change [RIYO_DB_VERSION]; (2) change [MIO_RECURRING_FROM] / [MIO_RECURRING_TO], [RIO_LABELS_FROM] / [RIO_LABELS_TO],
 * [LIO_STAGE1A_FROM] / [LIO_STAGE1A_TO] and [RIO_CIRCLES_FROM] / [RIO_CIRCLES_TO] (each migration is built from its two constants,
 * never from literals); (3) rename the exported schema `app/schemas/.../<n>.json` to the new number; (4) re-run every migration
 * test (they read the constants) and the schema and table-set tests; (5) check the schema diff against the previous version is
 * only this branch's own tables. No other main file names a version number. (Test lines pin numbers on purpose: restated in the
 * B labels build under the owner's lines, again in the Lio Stage 1A build under the owner's Stage 1A pins line of 27 Nov 2026
 * (RioQ2Q5Test twice, MioRecurringMigrationTest three times, AppLockScanTest, A20SourceScanTest and RioBLabelsMigrationTest three
 * times), and again in the circles build (DB v33) under the owner's standing build delegation: Master's pins P-01 to P-29 of the circles
 * phase 0 plan R4, section 5, with P-28 and P-29 added in its build.)
 */
const val RIYO_DB_VERSION = 33
/** The migration that adds the A22 tables: from the version `main` had when that branch started, to the version after it. */
const val MIO_RECURRING_FROM = 29
const val MIO_RECURRING_TO = 30
/** Signed RIO Amendment B, labels part (DB v31): the step after the A22 tables, to v31 (pinned when Lio Stage 1A took v32). */
const val RIO_LABELS_FROM = MIO_RECURRING_TO
const val RIO_LABELS_TO = 31
/** Signed Lio Stage 1A R7 (DB v32): the four Stage 1A tables, the step after B labels, to v32 (pinned when circles took v33). */
const val LIO_STAGE1A_FROM = RIO_LABELS_TO
const val LIO_STAGE1A_TO = 32
/**
 * Signed RIO Amendment A (circles), with the owner's D2 Option 3 line (L2498 item 3) and Q-R4 "Not now" (DB v33): the two circle
 * tables, the step after Lio Stage 1A, to [RIYO_DB_VERSION].
 */
const val RIO_CIRCLES_FROM = LIO_STAGE1A_TO
const val RIO_CIRCLES_TO = RIYO_DB_VERSION

/**
 * All notification data lives in this single on-device SQLite file (app-private storage,
 * encrypted at rest by Android's file-based encryption; excluded from backups in the manifest).
 */
@Database(
    entities = [NotificationEntity::class, RuleEntity::class, BehaviorEntity::class, CorrectionEntity::class, DailyStatsEntity::class,
        SpaceEntity::class, ReminderEntity::class, RuleLogEntity::class,
        UsageSessionEntity::class, UsageDayEntity::class, UsageAppDayEntity::class, BehaviourDayEntity::class,
        BehaviourGoalEntity::class, BehaviourExperimentEntity::class, LedgerEventEntity::class, SourceDayEntity::class,
        LifeDayEntity::class, LifeSnapshotEntity::class, LifeRecognitionEntity::class, StepHourEntity::class, PersonEntity::class, LifeMomentEntity::class, LioCandidateEntity::class, LioMemoryEntity::class,
        // Phase 2B-lite (docs/PHASE2B_LITE_PLAN.md): your own Place / Activity labels and their one-per-kind link to a Moment.
        UserLabelEntity::class, MomentLabelEntity::class,
        // Phase 2C-1 (docs/PHASE2C1_PLAN.md): Life Mirror weeks, statements, "Not true", switched-off templates, notes.
        MirrorWeekEntity::class, MirrorStatementEntity::class, MirrorNotTrueEntity::class, MirrorTemplateOffEntity::class, MirrorNoteEntity::class,
        LivenessEntity::class, BlindPeriodEntity::class,
        // Phase 2A (docs/PHASE2A_PLAN.md): the Shared Life Event Layer, coverage and consent registries, durable outbox.
        EvidenceItemEntity::class, CoverageIntervalEntity::class, CoverageTransitionEntity::class, EvidenceLinkEntity::class,
        EvidenceOutboxEntity::class, ConsentEntity::class,
        // Contract v1.9 (docs/PROFILE_SPEC.md): your profile, one row.
        UserProfileEntity::class,
        // M1 (docs/M1_CLOUD_READY_SEMANTICS.md): purpose-bound consent foundation (empty).
        PurposeConsentEntity::class,
        // Gate 3 (docs/GATE3_RIO_REWORK_DESIGN.md): RIO relationship context, keyed by the Core Person uid.
        RelationshipContextEntity::class,
        // Gate 4 (docs/GATE4_MOMENT_PEOPLE_INTENTIONS.md): Lio Moment→Person links; RIO Relationship Intentions.
        MomentPersonEntity::class, RelationshipIntentionEntity::class, IntentionPersonEntity::class,
        // Gate 5 (docs/RIO_RITUALS_CONTRACT.md): RIO Rituals (code name: anchors).
        AnchorEntity::class, AnchorPersonEntity::class,
        // P3-G1 (docs/phase3/RIO_RELATIONSHIP_SUGGESTIONS_CONTRACT.md): your "Not now" / "Not from this" choices only.
        RelationshipSuggestionSuppressionEntity::class,
        // Capture S4 (owner rulings OWNER-CAPTURE-RULINGS-2 (6)): content-free per-class daily counts.
        CaptureClassDayEntity::class,
        // A22 (signed R1/R2/R3): the subscription and AutoPay records the owner chose to keep, their last payments, and hashed "not a subscription" keys.
        MioRecurringEntity::class, MioRecurringPaymentEntity::class, MioRecurringDismissedEntity::class,
        // Signed Lio Stage 1A R7 (DB v32): your stars, left-out marks, collections and their members (by the Moment's uid).
        MemoryStarEntity::class, BookExclusionEntity::class, CollectionEntity::class, CollectionMemberEntity::class,
        // Signed RIO Amendment A (circles; DB v33): your circles (the place a column) and who you put in each (by the Core Person uid).
        RioCircleEntity::class, RioCircleMemberEntity::class],
    version = RIYO_DB_VERSION,
    exportSchema = true,
)
abstract class RiyoDatabase : RoomDatabase() {
    abstract fun notifications(): NotificationDao
    abstract fun rules(): RuleDao
    abstract fun behavior(): BehaviorDao
    abstract fun corrections(): CorrectionDao
    abstract fun stats(): StatsDao
    abstract fun spaces(): SpaceDao
    abstract fun reminders(): ReminderDao
    abstract fun ruleLog(): RuleLogDao
    abstract fun usage(): UsageDao
    abstract fun change(): ChangeDao
    abstract fun ledger(): LedgerDao
    abstract fun life(): LifeDao
    abstract fun people(): PeopleDao
    abstract fun relationships(): RelationshipDao
    abstract fun momentPeople(): MomentPeopleDao
    abstract fun lio(): LioDao
    abstract fun visibility(): VisibilityDao
    abstract fun evidence(): EvidenceDao
    abstract fun mirror(): MirrorDao
    abstract fun profile(): ProfileDao
    abstract fun captureClasses(): CaptureClassDao
    abstract fun mioRecurring(): MioRecurringDao
    abstract fun lioCentre(): LioCentreDao

    companion object {
        /**
         * v1 (0.1 MVP) → v2 (0.2): adds Event fields and shade-reaction fields.
         * Purely additive, so every stored notification, rule and learned preference survives.
         * Existing rows get eventVersion = 0 and are re-read by the event extractor on next start.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventType TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventTitle TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventAmount REAL")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventDueAt INTEGER")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventCounterparty TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventAction TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventVersion INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notifications ADD COLUMN shadeReaction INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notifications ADD COLUMN reactedAt INTEGER")
            }
        }

        /**
         * v2 (0.2) → v3 (Phase 2 MVP): attention lifecycle.
         *
         * v0.2 wrote isArchived = 1 for "✓ handled", for "Not important" (together with 👎) and for
         * "Archive". It is mapped once, then cleared so no row can hold two contradictory answers:
         *   archived + 👎            → DISMISSED
         *   archived                 → HANDLED
         *   not archived + 👎, unpinned → DISMISSED  (v0.2 "Mark not important" from a Space)
         *   everything else          → OPEN        (a pin always wins: the user asked to keep it)
         * No row is deleted; rules, learning, events and shade reactions are untouched.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notifications ADD COLUMN attentionState TEXT NOT NULL DEFAULT 'OPEN'")
                db.execSQL("ALTER TABLE notifications ADD COLUMN stateChangedAt INTEGER")
                // Filled on first start: the extractor version bump re-reads and re-scores every row.
                db.execSQL("ALTER TABLE notifications ADD COLUMN reasonCodes TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """UPDATE notifications SET
                         attentionState = CASE
                           WHEN isArchived = 1 AND feedback = -1 THEN 'DISMISSED'
                           WHEN isArchived = 1 THEN 'HANDLED'
                           WHEN feedback = -1 AND isPinned = 0 THEN 'DISMISSED'
                           ELSE 'OPEN' END,
                         stateChangedAt = CASE
                           WHEN isArchived = 1 OR (feedback = -1 AND isPinned = 0) THEN COALESCE(reactedAt, postedAt)
                           ELSE NULL END"""
                )
                db.execSQL("UPDATE notifications SET isArchived = 0")

                // Two-layer Space: until now the stored Space *was* the system's classification.
                db.execSQL("ALTER TABLE notifications ADD COLUMN systemCategory TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notifications ADD COLUMN categorySource TEXT NOT NULL DEFAULT 'SYSTEM'")
                db.execSQL("UPDATE notifications SET systemCategory = category")
                db.execSQL("ALTER TABLE rules ADD COLUMN targetSpace TEXT")
                db.execSQL("ALTER TABLE rules ADD COLUMN origin TEXT NOT NULL DEFAULT 'USER'")

                // Personal learning: handled counts and Space corrections.
                db.execSQL("ALTER TABLE behavior ADD COLUMN handled INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS corrections (
                         packageName TEXT NOT NULL, sender TEXT NOT NULL, toSpace TEXT NOT NULL, appName TEXT NOT NULL,
                         count INTEGER NOT NULL, declined INTEGER NOT NULL, updatedAt INTEGER NOT NULL,
                         PRIMARY KEY(packageName, sender, toSpace))"""
                )

                // Validation counters (numbers only).
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS daily_stats (
                         day TEXT NOT NULL, captured INTEGER NOT NULL DEFAULT 0, ignoredByPolicy INTEGER NOT NULL DEFAULT 0,
                         filteredAtSource INTEGER NOT NULL DEFAULT 0, grouped INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(day))"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_notifications_attentionState ON notifications(attentionState)")
            }
        }

        /**
         * v3 (0.3) → v4 (Phase 2B): custom Spaces.
         * Additive: a `spaces` table for user-created Spaces, and `overrideSpace` so a per-item move
         * is remembered apart from the derived effective Space. Default Spaces keep their enum names,
         * so no existing row changes except copying today's manual moves into overrideSpace.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS spaces (
                         id TEXT NOT NULL, name TEXT NOT NULL, icon TEXT NOT NULL, accent TEXT NOT NULL,
                         sortOrder INTEGER NOT NULL, enabled INTEGER NOT NULL, createdAt INTEGER NOT NULL,
                         updatedAt INTEGER NOT NULL, PRIMARY KEY(id))"""
                )
                db.execSQL("ALTER TABLE notifications ADD COLUMN overrideSpace TEXT")
                db.execSQL("UPDATE notifications SET overrideSpace = category WHERE categorySource = 'OVERRIDE'")
            }
        }

        /**
         * v4 (0.4) → v5 (Phase 2C): attention modes. Additive: which mode an item arrived under and
         * whether that mode held it back, plus numeric mode counters. Existing rows are NORMAL / not
         * held, which is true: modes did not exist before.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notifications ADD COLUMN modeAtArrival TEXT NOT NULL DEFAULT 'NORMAL'")
                db.execSQL("ALTER TABLE notifications ADD COLUMN heldByMode INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE daily_stats ADD COLUMN modeChanges INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE daily_stats ADD COLUMN quietedByMode INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE daily_stats ADD COLUMN surfacedDespiteMode INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE daily_stats ADD COLUMN overridesAfterMode INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v5 (0.5) → v6 (Phase 2C V2): remember the answer to a "treat as important?" suggestion.
         * One additive column. Conversations, conversation rules and conversation learning reuse
         * existing columns and need no schema change.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE behavior ADD COLUMN suggestion INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v6 (0.7) → v7 (pre-Phase-3): reminders and snooze, the user's accuracy labels, and a log of
         * rule changes for undo. Additive: two new tables and one nullable column.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notifications ADD COLUMN expectedLabel TEXT")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS reminders (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, notificationId INTEGER NOT NULL,
                       threadKey TEXT, remindAt INTEGER NOT NULL, createdAt INTEGER NOT NULL, kind TEXT NOT NULL, cancelled INTEGER NOT NULL)"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reminders_notificationId ON reminders (notificationId)")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS rule_log (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, at INTEGER NOT NULL, change TEXT NOT NULL,
                       ruleId INTEGER NOT NULL, scope TEXT NOT NULL, action TEXT NOT NULL, packageName TEXT, sender TEXT, category TEXT,
                       label TEXT NOT NULL, targetSpace TEXT, origin TEXT NOT NULL, undone INTEGER NOT NULL)"""
                )
            }
        }

        /**
         * v7 (0.8) → v8 (Phase 3A, Behaviour): three new tables for measured phone use. Additive:
         * nothing existing is touched.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS usage_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, packageName TEXT NOT NULL,
                       start INTEGER NOT NULL, `end` INTEGER NOT NULL, kind TEXT NOT NULL)"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_usage_sessions_start ON usage_sessions (start)")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS usage_days (day TEXT NOT NULL, screenTimeMs INTEGER NOT NULL, sessions INTEGER NOT NULL,
                       unlocks INTEGER NOT NULL, measuredFrom INTEGER NOT NULL, complete INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(day))"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS usage_app_days (day TEXT NOT NULL, packageName TEXT NOT NULL, foregroundMs INTEGER NOT NULL,
                       sessions INTEGER NOT NULL, PRIMARY KEY(day, packageName))"""
                )
            }
        }

        /**
         * v8 (0.10) → v9 (Phase 3B): one new table of daily behaviour rollups. Additive: nothing
         * existing is touched.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS behaviour_days (day TEXT NOT NULL, unlocks INTEGER NOT NULL, checks INTEGER,
                       quickChecks INTEGER, returnedSoon INTEGER, switches INTEGER NOT NULL, backAndForth INTEGER NOT NULL,
                       highSwitchHours INTEGER NOT NULL, longestMs INTEGER NOT NULL, longestHour INTEGER, repeatedRuns INTEGER NOT NULL,
                       repeatedSessions INTEGER NOT NULL, repeatedApps TEXT NOT NULL, bursts INTEGER, burstNotifications INTEGER,
                       linked INTEGER, respondedBursts INTEGER, lateNightMs INTEGER NOT NULL, focusMs INTEGER, focusChecks INTEGER,
                       focusSwitches INTEGER, focusLinked INTEGER, hourScreenMin TEXT NOT NULL, hourUnlocks TEXT NOT NULL,
                       hourChecks TEXT NOT NULL, hourShort TEXT NOT NULL, hourSwitches TEXT NOT NULL, hourLinked TEXT, hourBursts TEXT,
                       updatedAt INTEGER NOT NULL, PRIMARY KEY(day))"""
                )
            }
        }

        /**
         * v9 (0.11) → v10 (Phase 3C): goals and experiments tables, and exact notification taps in the
         * daily rollups. Additive: nothing existing is touched.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE behaviour_days ADD COLUMN tapped INTEGER")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS behaviour_goals (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL,
                       metric TEXT NOT NULL, baseline REAL, baselineLow REAL, baselineHigh REAL, baselineDays INTEGER NOT NULL,
                       target REAL NOT NULL, startDay TEXT NOT NULL, endDay TEXT, status TEXT NOT NULL, createdAt INTEGER NOT NULL,
                       updatedAt INTEGER NOT NULL)"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS behaviour_experiments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, goalId INTEGER,
                       type TEXT NOT NULL, title TEXT NOT NULL, hypothesis TEXT NOT NULL, intervention TEXT NOT NULL, metric TEXT NOT NULL,
                       target REAL, durationDays INTEGER NOT NULL, startDay TEXT NOT NULL, status TEXT NOT NULL, baseline REAL,
                       baselineLow REAL, baselineHigh REAL, baselineDays INTEGER NOT NULL, baselineScreenMin REAL, approvedAt INTEGER,
                       resultValue REAL, resultDays INTEGER, resultScreenMin REAL, resultConfidence TEXT, feedback TEXT, ease TEXT,
                       keep INTEGER, timeUse TEXT, heldCount INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"""
                )
            }
        }

        /** v10 → v11 (Phase 5A): the content-free ledger. Two new tables; nothing existing changes. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS event_ledger (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, kind TEXT NOT NULL,
                       stage TEXT NOT NULL, packageName TEXT NOT NULL, appName TEXT NOT NULL, startedAt INTEGER NOT NULL,
                       updatedAt INTEGER NOT NULL, updates INTEGER NOT NULL, done INTEGER NOT NULL, memberIds TEXT NOT NULL)"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_event_ledger_updatedAt ON event_ledger (updatedAt)")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS source_days (day TEXT NOT NULL, source TEXT NOT NULL, packageName TEXT NOT NULL,
                       appName TEXT NOT NULL, label TEXT NOT NULL, isPerson INTEGER NOT NULL, received INTEGER NOT NULL,
                       mattered INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(day, source))"""
                )
            }
        }

        /** v11 → v12 (Life Tree): four new tables of aggregates; nothing existing changes. */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS life_days (day TEXT NOT NULL, coverage REAL NOT NULL, screenMs INTEGER, unlocks INTEGER,
                       checks INTEGER, switches INTEGER, repeatedRuns INTEGER, longestFocusMs INTEGER, focusStretches INTEGER, lateNightMs INTEGER,
                       firstUseMin INTEGER, lastUseMin INTEGER, restStart INTEGER, restEnd INTEGER, restMs INTEGER, awayMs INTEGER,
                       longestAwayMs INTEGER, domainMinutes TEXT NOT NULL, notifSurfaced INTEGER, notifHeld INTEGER, steps INTEGER,
                       activeMin INTEGER, hourScreenMin TEXT, focusModeMs INTEGER, updatedAt INTEGER NOT NULL, PRIMARY KEY(day))"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS life_snapshots (day TEXT NOT NULL, version INTEGER NOT NULL, mood TEXT NOT NULL, root REAL,
                       trunk REAL, water REAL, branches TEXT NOT NULL, leaf TEXT, season TEXT, seasonSince TEXT, seasonCandidate TEXT,
                       candidateSince TEXT, atmosphere TEXT NOT NULL, atmosphereIntensity REAL NOT NULL, confidence TEXT NOT NULL,
                       completeness TEXT NOT NULL, evidenceCount INTEGER NOT NULL, growth REAL NOT NULL, soil REAL NOT NULL,
                       returnedMin INTEGER, PRIMARY KEY(day))"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS life_recognitions (kind TEXT NOT NULL, level TEXT NOT NULL, since TEXT NOT NULL,
                       evidence TEXT NOT NULL, days INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(kind))"""
                )
                db.execSQL("CREATE TABLE IF NOT EXISTS step_hours (hour INTEGER NOT NULL, steps INTEGER NOT NULL, PRIMARY KEY(hour))")
            }
        }

        /** v12 → v13 (Life 4A): people and their moments. Purely additive; every existing table is untouched. */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS people (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, relationship TEXT NOT NULL,
                       label TEXT, important INTEGER NOT NULL, note TEXT, contactKey TEXT, senderLabel TEXT, source TEXT NOT NULL, confidence TEXT NOT NULL,
                       privacy TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS life_moments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, personId INTEGER, kind TEXT NOT NULL, title TEXT,
                       month INTEGER NOT NULL, day INTEGER NOT NULL, year INTEGER, recurring INTEGER NOT NULL, source TEXT NOT NULL, confidence TEXT NOT NULL,
                       confirmedAt INTEGER NOT NULL, remind INTEGER NOT NULL, handledFor TEXT, snoozedUntil INTEGER, expiresAt INTEGER,
                       createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_life_moments_personId ON life_moments (personId)")
            }
        }

        /** v13 → v14 (Lio): possible moments and confirmed experiences. Purely additive. */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS lio_candidates (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL, start INTEGER NOT NULL,
                       `end` INTEGER NOT NULL, placeKey TEXT NOT NULL, placeLabel TEXT NOT NULL, category TEXT NOT NULL, guess TEXT, strength TEXT NOT NULL,
                       reasons TEXT NOT NULL, evidence TEXT NOT NULL, state TEXT NOT NULL, returnAfterDays INTEGER, returnNote TEXT,
                       createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)"""
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_lio_candidates_key ON lio_candidates (`key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lio_candidates_state ON lio_candidates (state)")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS lio_memories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, start INTEGER NOT NULL, `end` INTEGER NOT NULL,
                       placeKey TEXT, placeLabel TEXT, experienceType TEXT NOT NULL, category TEXT, valueTags TEXT NOT NULL, rating TEXT, repeatIntent TEXT,
                       notes TEXT, evidenceSummary TEXT NOT NULL, confirmationSource TEXT NOT NULL, phoneActiveMin INTEGER, unlocks INTEGER,
                       createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"""
                )
            }
        }

        /** v14 → v15: Health Connect fields on life_days (sleep is measured, exercise minutes). Nothing else changes. */
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE life_days ADD COLUMN restMeasured INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE life_days ADD COLUMN exerciseMin INTEGER")
            }
        }

        /** v15 → v16 (Log a moment): what a moment you logged meant. One nullable column; nothing else changes. */
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lio_memories ADD COLUMN meaning TEXT DEFAULT NULL")
            }
        }

        /**
         * v16 → v17 (Contract v4): liveness and unobserved intervals (Decision 9); further v4 changes are added here before release.
         */
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `liveness` (`id` INTEGER NOT NULL, `lastAliveAt` INTEGER NOT NULL, `connected` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `blind_periods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER, `reason` TEXT NOT NULL, `notified` INTEGER NOT NULL, `noticeSeen` INTEGER NOT NULL, `noticeDismissed` INTEGER NOT NULL, `suppressed` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_blind_periods_start` ON `blind_periods` (`start`)")
                // Decision 5: per-sender rows used raw sender keys; they are rebuilt from current notifications, hashed.
                db.execSQL("DELETE FROM source_days WHERE isPerson = 1")
                // Decision 8: explicit negatives per source per day, for Worth It.
                db.execSQL("ALTER TABLE source_days ADD COLUMN notImportant INTEGER NOT NULL DEFAULT 0")
                // Decision 1: relay presentation per instance (never re-posted once removed).
                db.execSQL("ALTER TABLE notifications ADD COLUMN relayState INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE notifications SET relayState = 1 WHERE shadeReaction = 7")
                // Decision 4: attention instances; Decision 3: Pin learns apart from 👍.
                db.execSQL("ALTER TABLE notifications ADD COLUMN instanceId INTEGER")
                db.execSQL("ALTER TABLE notifications ADD COLUMN instanceEnd INTEGER")
                db.execSQL("ALTER TABLE behavior ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v17 → v18 (Phase 2A, docs/PHASE2A_PLAN.md): the Shared Life Event Layer, coverage and consent registries and the
         * durable outbox. New tables only; no Phase 1 table or row changes. The layer fills by reconciliation after upgrade.
         */
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `evidence_items` (`id` TEXT NOT NULL, `version` INTEGER NOT NULL, `schemaVersion` INTEGER NOT NULL, `ruleVersion` INTEGER NOT NULL, `domain` TEXT NOT NULL, `type` TEXT NOT NULL, `subjectRef` TEXT NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER NOT NULL, `offsetMinutes` INTEGER NOT NULL, `observedAt` INTEGER NOT NULL, `confidence` TEXT NOT NULL, `provenance` TEXT NOT NULL, `sourceKind` TEXT, `basisRefs` TEXT NOT NULL, `consentScope` TEXT NOT NULL, `sensitivity` TEXT NOT NULL, `retention` TEXT NOT NULL, `expiresAt` INTEGER, `summary` TEXT NOT NULL, `fingerprint` TEXT NOT NULL, `lifecycle` TEXT NOT NULL, `tombstoneReason` TEXT, `tombstonedAt` INTEGER, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`, `version`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_evidence_items_lifecycle_domain_type_start` ON `evidence_items` (`lifecycle`, `domain`, `type`, `start`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_evidence_items_expiresAt` ON `evidence_items` (`expiresAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_evidence_items_subjectRef` ON `evidence_items` (`subjectRef`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `coverage_intervals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `domain` TEXT NOT NULL, `source` TEXT NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER NOT NULL, `state` TEXT NOT NULL, `reason` TEXT NOT NULL, `retention` TEXT NOT NULL, `expiresAt` INTEGER, `ruleVersion` INTEGER NOT NULL, `computedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_coverage_intervals_domain_source_start` ON `coverage_intervals` (`domain`, `source`, `start`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_coverage_intervals_expiresAt` ON `coverage_intervals` (`expiresAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `coverage_transitions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `domain` TEXT NOT NULL, `source` TEXT NOT NULL, `at` INTEGER NOT NULL, `permitted` INTEGER NOT NULL, `reason` TEXT NOT NULL, `retention` TEXT NOT NULL, `expiresAt` INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_coverage_transitions_domain_source_at` ON `coverage_transitions` (`domain`, `source`, `at`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_coverage_transitions_expiresAt` ON `coverage_transitions` (`expiresAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `evidence_links` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `ruleVersion` INTEGER NOT NULL, `fromId` TEXT NOT NULL, `toIds` TEXT NOT NULL, `state` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_evidence_links_fromId` ON `evidence_links` (`fromId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_evidence_links_state` ON `evidence_links` (`state`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `evidence_outbox` (`workKey` TEXT NOT NULL, `kind` TEXT NOT NULL, `enqueuedAt` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, `nextAttemptAt` INTEGER NOT NULL, `lastError` TEXT, PRIMARY KEY(`workKey`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_evidence_outbox_nextAttemptAt` ON `evidence_outbox` (`nextAttemptAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `consent_registry` (`scope` TEXT NOT NULL, `granted` INTEGER NOT NULL, `grantable` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `revokedAt` INTEGER, PRIMARY KEY(`scope`))")
            }
        }

        /**
         * v18 → v19 (Phase 2B-lite, docs/PHASE2B_LITE_PLAN.md): a Moment's optional title, occurred-time offset and time
         * source (all NULL on existing rows, which keep their time), and your own labels. Additive only; nothing is lost.
         */
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `lio_memories` ADD COLUMN `title` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `lio_memories` ADD COLUMN `occurredOffsetMinutes` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `lio_memories` ADD COLUMN `timeSource` TEXT DEFAULT NULL")
                db.execSQL("CREATE TABLE IF NOT EXISTS `user_labels` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `text` TEXT NOT NULL, `textKey` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `lastUsedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_user_labels_kind_textKey` ON `user_labels` (`kind`, `textKey`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `moment_labels` (`memoryId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `labelId` INTEGER NOT NULL, PRIMARY KEY(`memoryId`, `kind`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_moment_labels_labelId` ON `moment_labels` (`labelId`)")
            }
        }

        /** v19 → v20 (Phase 2C-1, docs/PHASE2C1_PLAN.md): the Life Mirror tables. New tables only; nothing existing changes. */
        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `mirror_weeks` (`weekStart` TEXT NOT NULL, `zone` TEXT NOT NULL, `ruleVersion` INTEGER NOT NULL, `paramsVersion` INTEGER NOT NULL, `generatedAt` INTEGER NOT NULL, `expiredStatements` INTEGER NOT NULL, PRIMARY KEY(`weekStart`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `mirror_statements` (`id` TEXT NOT NULL, `weekStart` TEXT NOT NULL, `template` TEXT NOT NULL, `templateVersion` INTEGER NOT NULL, `rank` INTEGER NOT NULL, `text` TEXT NOT NULL, `why` TEXT NOT NULL, `evidenceIds` TEXT NOT NULL, `linkId` TEXT, `state` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mirror_statements_weekStart` ON `mirror_statements` (`weekStart`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `mirror_not_true` (`template` TEXT NOT NULL, `weekStart` TEXT NOT NULL, `at` INTEGER NOT NULL, PRIMARY KEY(`template`, `weekStart`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `mirror_template_off` (`template` TEXT NOT NULL, `since` INTEGER NOT NULL, PRIMARY KEY(`template`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `mirror_notes` (`weekStart` TEXT NOT NULL, `text` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`weekStart`))")
            }
        }

        /** v20 → v21 (contract v1.9, docs/PROFILE_SPEC.md): your profile, one row. New table only; nothing existing changes. */
        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `user_profile` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `birthYear` INTEGER NOT NULL, `birthMonth` INTEGER NOT NULL, `birthDay` INTEGER NOT NULL, `email` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        /**
         * M1 (docs/M1_CLOUD_READY_SEMANTICS.md), additive only: a random global ID (UUID v4) for every future-syncable record,
         * filled for existing rows and unique; and the empty purpose-bound consent table (no existing consent migrated into it).
         * No existing column, ID, evidence ID, link ID, evidence subject or fingerprint changes. [IdentityTriggers] (also
         * installed on every open) keep IDs from ever changing.
         */
        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                IdentityTriggers.TABLES.forEach { t ->
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("UPDATE `$t` SET `uid` = ${IdentityTriggers.UUID_V4} WHERE `uid` = ''")
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_${t}_uid` ON `$t` (`uid`)")
                }
                db.execSQL("CREATE TABLE IF NOT EXISTS `purpose_consents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `purpose` TEXT NOT NULL, " +
                    "`dataClass` TEXT NOT NULL, `scope` TEXT NOT NULL, `grantedAt` INTEGER NOT NULL, `noticeVersion` INTEGER NOT NULL, `revokedAt` INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purpose_consents_purpose_dataClass_scope` ON `purpose_consents` (`purpose`, `dataClass`, `scope`)")
                IdentityTriggers.install(db)
            }
        }

        /**
         * Gate 2, RIO contract v2.0 #40: a Person holds no contact ID and no notification sender identifier. `people` is
         * rebuilt without `contactKey` and `senderLabel` (their values are dropped, not moved anywhere). Every other column,
         * every id and uid, and the auto-number counter are kept; no table references `people` by foreign key, so no date or
         * Moment is touched. The uid index and triggers are recreated. Nothing else changes.
         */
        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cols = "`id`, `name`, `relationship`, `label`, `important`, `note`, `source`, `confidence`, `privacy`, `createdAt`, `updatedAt`, `uid`"
                val seq = db.query("SELECT seq FROM sqlite_sequence WHERE name = 'people'").use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                db.execSQL("CREATE TABLE `people_v23` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `relationship` TEXT NOT NULL, " +
                    "`label` TEXT, `important` INTEGER NOT NULL, `note` TEXT, `source` TEXT NOT NULL, `confidence` TEXT NOT NULL, `privacy` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `uid` TEXT NOT NULL DEFAULT '')")
                db.execSQL("INSERT INTO `people_v23` ($cols) SELECT $cols FROM `people`")
                db.execSQL("DROP TABLE `people`")
                db.execSQL("ALTER TABLE `people_v23` RENAME TO `people`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_people_uid` ON `people` (`uid`)")
                // Never reuse the id of someone deleted before the rebuild.
                if (seq != null) db.execSQL("UPDATE sqlite_sequence SET seq = MAX(seq, $seq) WHERE name = 'people'")
                IdentityTriggers.install(db)
            }
        }

        /**
         * Gate 3 (docs/GATE3_RIO_REWORK_DESIGN.md), additive only: the Core People Directory's visibility and lifecycle on
         * `people` (everyone stays ACTIVE and visible), and RIO's empty `relationship_context` table. Nothing is converted
         * from the legacy relationship / label / note values (F4); no other table changes.
         */
        val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `people` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `people` ADD COLUMN `lifecycle` TEXT NOT NULL DEFAULT 'ACTIVE'")
                db.execSQL("ALTER TABLE `people` ADD COLUMN `deletedAt` INTEGER")
                db.execSQL("ALTER TABLE `people` ADD COLUMN `purgeAt` INTEGER")
                db.execSQL("ALTER TABLE `people` ADD COLUMN `purgeAttempts` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `relationship_context` (`personUid` TEXT NOT NULL, `label` TEXT, `contextNote` TEXT, " +
                    "`season` TEXT, `seasonSetAt` INTEGER, `suggestions` TEXT, `pausedUntilDay` TEXT, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`personUid`))")
            }
        }

        /**
         * Gate 4 (docs/GATE4_MOMENT_PEOPLE_INTENTIONS.md), additive only: three empty tables. Lio's Moment→Person links, and
         * RIO's Relationship Intentions (with an M1 identity) and their people. Nothing is converted or linked by Riyo.
         */
        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `moment_people` (`memoryId` INTEGER NOT NULL, `personUid` TEXT NOT NULL, PRIMARY KEY(`memoryId`, `personUid`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_moment_people_personUid` ON `moment_people` (`personUid`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `relationship_intentions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `text` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `editedAt` INTEGER NOT NULL, `uid` TEXT NOT NULL DEFAULT '')")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_relationship_intentions_uid` ON `relationship_intentions` (`uid`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `intention_people` (`intentionId` INTEGER NOT NULL, `personUid` TEXT NOT NULL, PRIMARY KEY(`intentionId`, `personUid`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_intention_people_personUid` ON `intention_people` (`personUid`)")
                IdentityTriggers.install(db)
            }
        }

        /**
         * Gate 5 (docs/RIO_RITUALS_CONTRACT.md), additive only: two empty RIO tables for Rituals ("anchors" in code), the M1
         * identity trigger for them, and the trigger that clears a Ritual's reference when its Lio date is deleted. Nothing
         * existing changes; no evidence identity is touched.
         */
        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `relationship_anchors` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `text` TEXT NOT NULL, " +
                    "`rhythm` TEXT NOT NULL, `weekday` INTEGER, `dayOfMonth` INTEGER, `month` INTEGER, `day` INTEGER, `lifeMomentUid` TEXT, " +
                    "`archived` INTEGER NOT NULL DEFAULT 0, `createdAt` INTEGER NOT NULL, `editedAt` INTEGER NOT NULL, `uid` TEXT NOT NULL DEFAULT '')")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_relationship_anchors_uid` ON `relationship_anchors` (`uid`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `anchor_people` (`anchorId` INTEGER NOT NULL, `personUid` TEXT NOT NULL, PRIMARY KEY(`anchorId`, `personUid`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_anchor_people_personUid` ON `anchor_people` (`personUid`)")
                IdentityTriggers.install(db)
                RitualTriggers.install(db)
            }
        }

        /**
         * Gate 7A (Gate 6 decisions, approved): `people` is rebuilt without the legacy fixed `relationship` type (REPLACE,
         * then drop), `important` (DELETE: a ranking signal) and `confidence` (DELETE: every person is user-confirmed). Every
         * other column is copied as is: id, uid, name, the legacy label and note (the note moves into RIO only by the user's
         * "Use as context"), source and privacy (Core), hidden, lifecycle and purge state. Ids, uids and the auto-number
         * counter are kept; no table references `people` by foreign key, so dates, Moments, links, Intentions, Rituals and
         * relationship context are untouched. The uid index and triggers are recreated. Nothing is converted or inferred.
         */
        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cols = "`id`, `name`, `label`, `note`, `source`, `privacy`, `createdAt`, `updatedAt`, `uid`, `hidden`, `lifecycle`, " +
                    "`deletedAt`, `purgeAt`, `purgeAttempts`"
                val seq = db.query("SELECT seq FROM sqlite_sequence WHERE name = 'people'").use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                db.execSQL("CREATE TABLE `people_v27` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `label` TEXT, " +
                    "`note` TEXT, `source` TEXT NOT NULL, `privacy` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "`uid` TEXT NOT NULL DEFAULT '', `hidden` INTEGER NOT NULL DEFAULT 0, `lifecycle` TEXT NOT NULL DEFAULT 'ACTIVE', " +
                    "`deletedAt` INTEGER, `purgeAt` INTEGER, `purgeAttempts` INTEGER NOT NULL DEFAULT 0)")
                db.execSQL("INSERT INTO `people_v27` ($cols) SELECT $cols FROM `people`")
                db.execSQL("DROP TABLE `people`")
                db.execSQL("ALTER TABLE `people_v27` RENAME TO `people`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_people_uid` ON `people` (`uid`)")
                // Never reuse the id of someone deleted before the rebuild.
                if (seq != null) db.execSQL("UPDATE sqlite_sequence SET seq = MAX(seq, $seq) WHERE name = 'people'")
                IdentityTriggers.install(db)
            }
        }


        /**
         * P3-G1 (docs/phase3/RIO_RELATIONSHIP_SUGGESTIONS_CONTRACT.md §11.2), additive only: one empty RIO table for your
         * "Not now" / "Not from this" choices. Nothing existing changes: People, Intentions, Rituals, remembered dates, and
         * every evidence ID, link ID and fingerprint stay as they are.
         */
        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `relationship_suggestion_suppressions` (`personUid` TEXT NOT NULL, `intentionUid` TEXT NOT NULL, " +
                    "`kind` TEXT NOT NULL, `untilLocalDate` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`personUid`, `intentionUid`, `kind`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_relationship_suggestion_suppressions_intentionUid` ON `relationship_suggestion_suppressions` (`intentionUid`)")
            }
        }
        /**
         * Capture S4 (owner rulings OWNER-CAPTURE-RULINGS-2 (6), OWNER-CAPTURE-S1S4-ANSWERS), additive only: one empty,
         * content-free table of per-day counts by capture class (integers and the day; no package, key, title or text; no
         * triggers). Nothing existing changes.
         */
        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `capture_class_days` (`day` TEXT NOT NULL, `keepLive` INTEGER NOT NULL DEFAULT 0, " +
                    "`ongoingUnclassified` INTEGER NOT NULL DEFAULT 0, `groupSummary` INTEGER NOT NULL DEFAULT 0, `media` INTEGER NOT NULL DEFAULT 0, " +
                    "`progress` INTEGER NOT NULL DEFAULT 0, `serviceSystem` INTEGER NOT NULL DEFAULT 0, `empty` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`day`))")
            }
        }
        /**
         * Signed RIO Amendment B, labels part (B1 3; storage S1 by the owner's G1-Q2): two nullable columns for personal labels 2
         * and 3. Additive only: no row is read, converted or deleted; the existing `label` stays label 1 word for word; Core's
         * legacy `people.label` is untouched (G1-Q6). Built from [RIO_LABELS_FROM] / [RIO_LABELS_TO]. Declared here, before the
         * A22 migration, only so the A22 migration's own source region stays as it was; it runs after it (see [ALL_MIGRATIONS]).
         */
        val MIGRATION_RIO_LABELS = object : Migration(RIO_LABELS_FROM, RIO_LABELS_TO) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `relationship_context` ADD COLUMN `label2` TEXT")
                db.execSQL("ALTER TABLE `relationship_context` ADD COLUMN `label3` TEXT")
            }
        }
        /**
         * Signed Lio Stage 1A R7 (section 3.4): `CREATE TABLE IF NOT EXISTS` for exactly four tables, `memory_star`,
         * `book_exclusion`, `collection` and `collection_member`, and the one unique index "uid (random, unique)" needs. Additive
         * only: no existing row is read, converted or deleted; no person column, count, rank or time-of-use column; no
         * preserved-book table. `collection`'s uid triggers come from [IdentityTriggers] ("LATER") on every open. Built from
         * [LIO_STAGE1A_FROM] / [LIO_STAGE1A_TO]. Declared here, before the A22 migration, so the A22 migration's own source region
         * stays as it was; it runs last (see [ALL_MIGRATIONS]).
         */
        val MIGRATION_LIO_STAGE1A = object : Migration(LIO_STAGE1A_FROM, LIO_STAGE1A_TO) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `memory_star` (`memoryUid` TEXT NOT NULL, PRIMARY KEY(`memoryUid`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `book_exclusion` (`bookKey` TEXT NOT NULL, `memoryUid` TEXT NOT NULL, PRIMARY KEY(`bookKey`, `memoryUid`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `collection` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL DEFAULT '', " +
                    "`name` TEXT NOT NULL, `position` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_collection_uid` ON `collection` (`uid`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `collection_member` (`collectionId` INTEGER NOT NULL, `memoryUid` TEXT NOT NULL, PRIMARY KEY(`collectionId`, `memoryUid`))")
            }
        }
        /**
         * Signed RIO Amendment A (circles) with the owner's D2 Option 3 line (L2498 item 3) and Q-R4 "Not now": CREATE TABLE IF NOT EXISTS
         * for exactly two tables, `rio_circles` (the place a column) and `rio_circle_members`, and their three indexes. Additive only: no
         * existing row is read, converted or deleted; nothing from the legacy `people.relationship` (removed by Gate 6). No drawing table.
         * `rio_circles`' uid triggers come from [IdentityTriggers] ("LATER") on every open. Built from [RIO_CIRCLES_FROM] / [RIO_CIRCLES_TO].
         * Declared before the A22 migration so its source region stays as it was; it runs last (see [ALL_MIGRATIONS]).
         */
        val MIGRATION_RIO_CIRCLES = object : Migration(RIO_CIRCLES_FROM, RIO_CIRCLES_TO) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `rio_circles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL DEFAULT '', " +
                    "`name` TEXT NOT NULL, `place` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_uid` ON `rio_circles` (`uid`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_place` ON `rio_circles` (`place`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `rio_circle_members` (`circleUid` TEXT NOT NULL, `personUid` TEXT NOT NULL, PRIMARY KEY(`circleUid`, `personUid`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rio_circle_members_personUid` ON `rio_circle_members` (`personUid`)")
            }
        }
        /**
         * A22 R1: three new tables for the subscription and AutoPay records the owner keeps. Nothing existing changes, no existing
         * row is touched, the three tables start empty. Built from [MIO_RECURRING_FROM] / [MIO_RECURRING_TO].
         */
        val MIGRATION_MIO_RECURRING = object : Migration(MIO_RECURRING_FROM, MIO_RECURRING_TO) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `mio_recurring` (`id` TEXT NOT NULL, `displayName` TEXT NOT NULL, `merchantKey` TEXT NOT NULL, " +
                    "`inSubscriptions` INTEGER NOT NULL, `autopayStatus` TEXT NOT NULL, `autopayConfirmedDay` TEXT, `lastAutopayNoticeDay` TEXT, " +
                    "`currency` TEXT NOT NULL, `typicalAmountMinor` INTEGER NOT NULL, `intervalKind` TEXT NOT NULL, `intervalProvenance` TEXT, " +
                    "`lifecycle` TEXT NOT NULL, `lifecycleDay` TEXT NOT NULL, `askedForCycleDay` TEXT, `provenance` TEXT NOT NULL, `sourceKind` TEXT, " +
                    "`createdDay` TEXT NOT NULL, `updatedDay` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mio_recurring_merchantKey` ON `mio_recurring` (`merchantKey`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `mio_recurring_payments` (`id` TEXT NOT NULL, `recordId` TEXT NOT NULL, `payDay` TEXT NOT NULL, " +
                    "`amountMinor` INTEGER NOT NULL, `role` TEXT NOT NULL, `uncertain` INTEGER NOT NULL, `evidenceKey` TEXT, `entrySource` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mio_recurring_payments_recordId_payDay` ON `mio_recurring_payments` (`recordId`, `payDay`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_mio_recurring_payments_recordId_evidenceKey` ON `mio_recurring_payments` (`recordId`, `evidenceKey`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `mio_recurring_dismissed` (`keyHash` TEXT NOT NULL, `dismissedDay` TEXT NOT NULL, PRIMARY KEY(`keyHash`))")
            }
        }
        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_MIO_RECURRING, MIGRATION_RIO_LABELS, MIGRATION_LIO_STAGE1A, MIGRATION_RIO_CIRCLES)

        const val NAME = "riyo.db"

        /** Contract v4 (Decision 5): deleted content is overwritten, not just unlinked; triggers installed on every open. */
        val OPEN_CALLBACK = object : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                // Contract V4 Decision 5: deleted content is overwritten, not just unlinked. A pragma cursor only runs when
                // stepped: close() alone ran nothing on the phone's SQLCipher (same bug class as recursive_triggers below),
                // so secure_delete stayed at its SQLCipher default. moveToFirst() forces the pragma to execute.
                runCatching { db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() } }
                // The uid keep-trigger restores a changed uid with its own UPDATE. With recursive triggers ON (the
                // SQLCipher build on the phone) that restore re-fires the trigger until "too many levels of trigger
                // recursion". Pin OFF so the device behaves like SQLite's default (and the JVM tests).
                // A pragma cursor only executes when stepped: close() alone ran nothing on the phone's SQLCipher (verified on the emulator).
                runCatching { db.query("PRAGMA recursive_triggers = OFF").use { it.moveToFirst() } }
                // Phase 2A: outbox entries written with their source facts (Freeze §28.2). If this ever failed, Phase 1
                // keeps working and the start-up reconciliation repairs the layer (Freeze §28.6).
                runCatching { EvidenceTriggers.install(db) }
                // M1: stable global IDs for future-syncable records (given at creation, never changed).
                runCatching { IdentityTriggers.install(db) }
                runCatching { RitualTriggers.install(db) }
            }
        }


        /**
         * @param passphrase non-null = the database is encrypted with SQLCipher (see [DatabaseStorage]).
         * @param name the database file; the app always uses the default [NAME]. Only the circles failed-migration device test passes
         *   its own test file name, so it goes through this same builder and open helper (circles phase 0 R4, M-7).
         */
        fun create(context: Context, passphrase: ByteArray? = null, name: String = NAME): RiyoDatabase =
            Room.databaseBuilder(context, RiyoDatabase::class.java, name)
                .addMigrations(*ALL_MIGRATIONS)
                .apply {
                    if (passphrase != null) {
                        System.loadLibrary("sqlcipher")
                        openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(passphrase))
                    }
                }
                // Contract v4 (Decision 5): deleted content is overwritten, not just unlinked.
                .addCallback(OPEN_CALLBACK)
                // DP-2 (D-S2): upgrades must migrate and a downgrade must NOT recreate the database. Riyo never erases its own database
                // on a version comparison: DatabaseStorage refuses a newer database first (NEWER_DATA), and a failure that still
                // reaches Room throws, to be shown as MIGRATION_FAILED with the original file kept.
                .build()
    }
}
