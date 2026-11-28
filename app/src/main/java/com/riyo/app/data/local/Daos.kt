package com.riyo.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Insert
    suspend fun insert(entity: NotificationEntity): Long

    @Update
    suspend fun update(entity: NotificationEntity)

    @Update
    suspend fun updateAll(entities: List<NotificationEntity>)

    @Query("SELECT * FROM notifications WHERE sbnKey = :key ORDER BY postedAt DESC LIMIT 1")
    suspend fun latestByKey(key: String): NotificationEntity?

    @Query("SELECT * FROM notifications WHERE id = :id")
    suspend fun getById(id: Long): NotificationEntity?

    @Query("SELECT * FROM notifications WHERE id = :id")
    fun observeById(id: Long): Flow<NotificationEntity?>

    /** Everything in the retention window; the UI slices it in memory (volumes are small). */
    @Query("SELECT * FROM notifications WHERE postedAt >= :since ORDER BY postedAt DESC")
    fun observeSince(since: Long): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE postedAt >= :since")
    suspend fun getSince(since: Long): List<NotificationEntity>

    /**
     * A22: the ONE query that feeds the owner's subscription records (attach, reconcile, suggestions): REAL rows only. A demo row
     * (sample data: "Try sample data") is never evidence of a payment, so it can never attach to a record or suggest one (Phase 2C).
     */
    @Query("SELECT * FROM notifications WHERE isDemo = 0 AND postedAt >= :from AND postedAt <= :to")
    suspend fun getRealBetween(from: Long, to: Long): List<NotificationEntity>

    /** A22: the ids of every row that still exists (the retention step keeps a payment's private key only while its source row exists). */
    @Query("SELECT id FROM notifications")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM notifications WHERE packageName = :pkg AND postedAt >= :since")
    suspend fun getByPackageSince(pkg: String, since: Long): List<NotificationEntity>

    @Query("SELECT COUNT(*) FROM notifications WHERE packageName = :pkg AND postedAt >= :since")
    suspend fun countByPackageSince(pkg: String, since: Long): Int

    @Query("SELECT COUNT(*) FROM notifications")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notifications")
    suspend fun count(): Int

    /**
     * 0.57.4: only the rows Home's bands can need. A row posted before [recent] (now - 49 h) that is not pinned, not an event,
     * not a dated item and not a learning signal (feedback or an opened original) is expired for good (AttentionLifecycle: 48 h
     * without a deadline) and cannot reach Attention, an event thread, an obligation or the learned model. Same set as HomeRows.keep.
     */
    @Query("SELECT * FROM notifications WHERE postedAt >= :since AND (postedAt >= :recent OR isPinned = 1 OR (eventType IS NOT NULL AND eventType != 'MESSAGE') OR eventDueAt IS NOT NULL " +
        "OR feedback != 0 OR shadeReaction = 1) ORDER BY postedAt DESC")
    suspend fun homeRows(since: Long, recent: Long): List<NotificationEntity>

    /** 0.57.2: one cheap aggregate over the columns a change to what needs you moves; the shade skips its recount when it is unchanged. Content-free numbers. */
    @Query("SELECT COUNT(*) || ':' || COALESCE(MAX(id),0) || ':' || COALESCE(MAX(postedAt),0) || ':' || COALESCE(MAX(stateChangedAt),0) || ':' || " +
        "COALESCE(MAX(reactedAt),0) || ':' || COALESCE(SUM(isRead),0) || ':' || COALESCE(SUM(relayState),0) || ':' || COALESCE(SUM(removedFromShade),0) FROM notifications")
    suspend fun inputStamp(): String

    @Query("UPDATE notifications SET attentionState = :state, stateChangedAt = :at WHERE id = :id")
    suspend fun setState(id: Long, state: String, at: Long)

    @Query("SELECT * FROM notifications WHERE packageName = :pkg")
    suspend fun getByPackage(pkg: String): List<NotificationEntity>

    /** A deleted Space: forget per-item choices for it (the rows themselves stay). */
    @Query("UPDATE notifications SET overrideSpace = NULL WHERE overrideSpace = :spaceId")
    suspend fun clearOverrideSpace(spaceId: String)

    @Query("UPDATE notifications SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE notifications SET feedback = :value WHERE id = :id")
    suspend fun setFeedback(id: Long, value: Int)

    @Query("UPDATE notifications SET expectedLabel = :label WHERE id = :id")
    suspend fun setExpectedLabel(id: Long, label: String?)

    /** The notification with this key left the shade: every row of it still there. Returns rows changed. */
    @Query("UPDATE notifications SET removedFromShade = 1, shadeReaction = :reaction, reactedAt = :at WHERE sbnKey = :key AND removedFromShade = 0")
    suspend fun markShadeReaction(key: String, reaction: Int, at: Long): Int

    /** The same, for the post that left and older ones only: a newer message under the same chat key stays. */
    @Query("UPDATE notifications SET removedFromShade = 1, shadeReaction = :reaction, reactedAt = :at WHERE sbnKey = :key AND removedFromShade = 0 AND postedAt <= :postTime")
    suspend fun markShadeReactionUpTo(key: String, reaction: Int, at: Long, postTime: Long): Int

    /**
     * F1: the same for a weak reaction (a bulk clear, Riyo's own tidy): rows whose reaction is [keep] (your app visit) only
     * leave the shade and keep that reaction, so they never come back to Home. Rows posted up to [postTime].
     */
    @Query("UPDATE notifications SET removedFromShade = 1, shadeReaction = CASE WHEN shadeReaction = :keep THEN shadeReaction ELSE :reaction END, reactedAt = CASE WHEN shadeReaction = :keep THEN reactedAt ELSE :at END WHERE sbnKey = :key AND removedFromShade = 0 AND postedAt <= :postTime")
    suspend fun markWeakShadeReactionUpTo(key: String, reaction: Int, at: Long, postTime: Long, keep: Int): Int

    /** Riyo's relay copies still waiting: when the newest was made (the fast seen-check's window, N1). */
    @Query("SELECT MAX(reactedAt) FROM notifications WHERE shadeReaction = :reaction AND attentionState = 'OPEN' AND isRead = 0 AND postedAt >= :since")
    suspend fun newestWithReaction(reaction: Int, since: Long): Long?

    /** The newest row with this key and content since [since] (a re-post of something already stored). */
    @Query("SELECT * FROM notifications WHERE sbnKey = :key AND contentHash = :hash AND postedAt >= :since ORDER BY postedAt DESC LIMIT 1")
    suspend fun latestByKeyAndHash(key: String, hash: Int, since: Long): NotificationEntity?

    /** An app took a notification down and put the same one straight back: it's still in the shade. */
    /** Seen in the app (Riyo-only apps): the reaction only; whether it is still in the shade is unchanged. */
    @Query("UPDATE notifications SET shadeReaction = :reaction, reactedAt = :at WHERE id = :id AND attentionState = 'OPEN'")
    suspend fun markSeenById(id: Long, reaction: Int, at: Long): Int

    @Query("UPDATE notifications SET removedFromShade = 0, shadeReaction = 0, reactedAt = NULL WHERE id = :id")
    suspend fun restoreToShade(id: Long)

    /** How many relayed items still wait (cheap check for the seen-in-app watcher). */
    @Query("SELECT COUNT(*) FROM notifications WHERE shadeReaction = :reaction AND attentionState = 'OPEN' AND isRead = 0 AND postedAt >= :since")
    suspend fun countWithReaction(reaction: Int, since: Long): Int

    @Query("UPDATE notifications SET relayState = :state WHERE id IN (:ids)")
    suspend fun setRelayState(ids: List<Long>, state: Int)

    /** Contract v4 Decision 4: which attention instance a row belongs to. */
    @Query("UPDATE notifications SET instanceId = :instanceId WHERE id = :id")
    suspend fun setInstance(id: Long, instanceId: Long)

    /** Contract v4 Decision 4: these rows' instance ended by itself (superseded, or its event settled). */
    @Query("UPDATE notifications SET instanceEnd = :end WHERE id IN (:ids) AND instanceEnd IS NULL")
    suspend fun setInstanceEnd(ids: List<Long>, end: Int)

    /** Rows of this Android notification marked as presented by Riyo's relay (restart recovery, Decision 1). */
    @Query("SELECT * FROM notifications WHERE sbnKey = :key AND shadeReaction = 7")
    suspend fun relayedByKey(key: String): List<NotificationEntity>

    @Query("SELECT * FROM notifications WHERE packageName = :pkg AND relayState IN (1, 3)")
    suspend fun relayPosted(pkg: String): List<NotificationEntity>

    /** Pull mode dashboard (Decision 1-A): every app with something relayed (posted or alerted). */
    @Query("SELECT DISTINCT packageName FROM notifications WHERE relayState IN (1, 3)")
    suspend fun relayPostedPackages(): List<String>

    /** Rows still showing under this Android notification (a chat's messages share one). */
    @Query("SELECT * FROM notifications WHERE sbnKey = :key AND removedFromShade = 0")
    suspend fun inShadeByKey(key: String): List<NotificationEntity>

    /** Rows whose event fields were produced by an older extractor (or before v2 existed). */
    @Query("SELECT * FROM notifications WHERE eventVersion < :version")
    suspend fun needingEventExtraction(version: Int): List<NotificationEntity>

    @Query("DELETE FROM notifications WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM notifications WHERE postedAt < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("DELETE FROM notifications WHERE packageName = :pkg")
    suspend fun deleteByPackage(pkg: String)

    @Query("DELETE FROM notifications WHERE isDemo = 1")
    suspend fun deleteDemo()

    @Query("DELETE FROM notifications")
    suspend fun deleteAll()
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules")
    suspend fun getAll(): List<RuleEntity>

    @Query("SELECT COUNT(*) || ':' || COALESCE(MAX(createdAt),0) FROM rules")
    suspend fun inputStamp(): String

    @Insert
    suspend fun insert(rule: RuleEntity): Long

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun delete(id: Long)

    /**
     * Removes priority/privacy rules for the same target before a new one is added (one such rule
     * per target). Space rules (MOVE_TO_SPACE) live in their own lane and are never touched here.
     */
    @Query(
        "DELETE FROM rules WHERE scope = :scope AND action != 'MOVE_TO_SPACE' " +
            "AND IFNULL(packageName, '') = IFNULL(:pkg, '') " +
            "AND IFNULL(sender, '') = IFNULL(:sender, '') " +
            "AND IFNULL(category, '') = IFNULL(:category, '')"
    )
    suspend fun deleteForTarget(scope: String, pkg: String?, sender: String?, category: String?)

    /** A deleted Space: remove rules that move items into it or mute/prioritize it. */
    @Query("DELETE FROM rules WHERE targetSpace = :spaceId OR category = :spaceId")
    suspend fun deleteForSpace(spaceId: String)

    /** One Space rule per app or sender. */
    @Query(
        "DELETE FROM rules WHERE scope = :scope AND action = 'MOVE_TO_SPACE' " +
            "AND IFNULL(packageName, '') = IFNULL(:pkg, '') AND IFNULL(sender, '') = IFNULL(:sender, '')"
    )
    suspend fun deleteSpaceRule(scope: String, pkg: String?, sender: String?)

    @Query("DELETE FROM rules")
    suspend fun deleteAll()
}

@Dao
interface SpaceDao {
    @Query("SELECT * FROM spaces ORDER BY sortOrder, createdAt")
    fun observeAll(): Flow<List<SpaceEntity>>

    @Query("SELECT * FROM spaces ORDER BY sortOrder, createdAt")
    suspend fun getAll(): List<SpaceEntity>

    @Query("SELECT * FROM spaces WHERE id = :id")
    suspend fun get(id: String): SpaceEntity?

    @Upsert
    suspend fun upsert(space: SpaceEntity)

    @Upsert
    suspend fun upsertAll(spaces: List<SpaceEntity>)

    @Query("DELETE FROM spaces WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM spaces")
    suspend fun deleteAll()
}

@Dao
interface StatsDao {
    @Query("INSERT OR IGNORE INTO daily_stats (day) VALUES (:day)")
    suspend fun ensure(day: String)

    @Query("UPDATE daily_stats SET captured = captured + 1 WHERE day = :day")
    suspend fun incCaptured(day: String)

    @Query("UPDATE daily_stats SET ignoredByPolicy = ignoredByPolicy + 1 WHERE day = :day")
    suspend fun incIgnoredByPolicy(day: String)

    @Query("UPDATE daily_stats SET filteredAtSource = filteredAtSource + 1 WHERE day = :day")
    suspend fun incFilteredAtSource(day: String)

    @Query("UPDATE daily_stats SET grouped = grouped + 1 WHERE day = :day")
    suspend fun incGrouped(day: String)

    @Query("UPDATE daily_stats SET modeChanges = modeChanges + 1 WHERE day = :day")
    suspend fun incModeChanges(day: String)

    @Query("UPDATE daily_stats SET quietedByMode = quietedByMode + 1 WHERE day = :day")
    suspend fun incQuietedByMode(day: String)

    @Query("UPDATE daily_stats SET surfacedDespiteMode = surfacedDespiteMode + 1 WHERE day = :day")
    suspend fun incSurfacedDespiteMode(day: String)

    @Query("UPDATE daily_stats SET overridesAfterMode = overridesAfterMode + 1 WHERE day = :day")
    suspend fun incOverridesAfterMode(day: String)

    @Query("SELECT * FROM daily_stats WHERE day >= :since ORDER BY day")
    fun observeSince(since: String): Flow<List<DailyStatsEntity>>

    @Query("DELETE FROM daily_stats WHERE day < :before")
    suspend fun deleteBefore(before: String)

    @Query("DELETE FROM daily_stats")
    suspend fun deleteAll()
}

/** v29, capture S4: per-day, per-class counts ([CaptureClassDayEntity]). One fixed query per column (no built SQL). */
@Dao
interface CaptureClassDao {
    @Query("INSERT OR IGNORE INTO capture_class_days (day) VALUES (:day)")
    suspend fun ensure(day: String)

    @Query("UPDATE capture_class_days SET keepLive = keepLive + 1 WHERE day = :day")
    suspend fun incKeepLive(day: String)

    @Query("UPDATE capture_class_days SET ongoingUnclassified = ongoingUnclassified + 1 WHERE day = :day")
    suspend fun incOngoingUnclassified(day: String)

    @Query("UPDATE capture_class_days SET groupSummary = groupSummary + 1 WHERE day = :day")
    suspend fun incGroupSummary(day: String)

    @Query("UPDATE capture_class_days SET media = media + 1 WHERE day = :day")
    suspend fun incMedia(day: String)

    @Query("UPDATE capture_class_days SET progress = progress + 1 WHERE day = :day")
    suspend fun incProgress(day: String)

    @Query("UPDATE capture_class_days SET serviceSystem = serviceSystem + 1 WHERE day = :day")
    suspend fun incServiceSystem(day: String)

    @Query("UPDATE capture_class_days SET empty = empty + 1 WHERE day = :day")
    suspend fun incEmpty(day: String)

    // S1 distinct posts (rule 5): a reclassified post moves its count. Never below zero.
    @Query("UPDATE capture_class_days SET keepLive = keepLive - 1 WHERE day = :day AND keepLive > 0")
    suspend fun decKeepLive(day: String)

    @Query("UPDATE capture_class_days SET ongoingUnclassified = ongoingUnclassified - 1 WHERE day = :day AND ongoingUnclassified > 0")
    suspend fun decOngoingUnclassified(day: String)

    @Query("UPDATE capture_class_days SET groupSummary = groupSummary - 1 WHERE day = :day AND groupSummary > 0")
    suspend fun decGroupSummary(day: String)

    @Query("UPDATE capture_class_days SET media = media - 1 WHERE day = :day AND media > 0")
    suspend fun decMedia(day: String)

    @Query("UPDATE capture_class_days SET progress = progress - 1 WHERE day = :day AND progress > 0")
    suspend fun decProgress(day: String)

    @Query("UPDATE capture_class_days SET serviceSystem = serviceSystem - 1 WHERE day = :day AND serviceSystem > 0")
    suspend fun decServiceSystem(day: String)

    @Query("UPDATE capture_class_days SET empty = empty - 1 WHERE day = :day AND empty > 0")
    suspend fun decEmpty(day: String)

    @Query("SELECT * FROM capture_class_days WHERE day = :day")
    suspend fun forDay(day: String): CaptureClassDayEntity?

    /** Inclusive range of yyyy-MM-dd days, oldest first. */
    @Query("SELECT * FROM capture_class_days WHERE day >= :from AND day <= :to ORDER BY day")
    suspend fun between(from: String, to: String): List<CaptureClassDayEntity>

    @Query("DELETE FROM capture_class_days WHERE day < :before")
    suspend fun deleteBefore(before: String)

    @Query("DELETE FROM capture_class_days")
    suspend fun deleteAll()
}

@Dao
interface CorrectionDao {
    /** Decision 5: learned state expires after 180 days untouched. */
    @Query("DELETE FROM corrections WHERE updatedAt < :before")
    suspend fun deleteUntouchedBefore(before: Long): Int

    @Query("SELECT * FROM corrections WHERE packageName = :pkg AND sender = :sender AND toSpace = :to")
    suspend fun get(pkg: String, sender: String, to: String): CorrectionEntity?

    @Upsert
    suspend fun upsert(entity: CorrectionEntity)

    @Query("SELECT * FROM corrections WHERE packageName = :pkg")
    fun observeFor(pkg: String): Flow<List<CorrectionEntity>>

    @Query("SELECT * FROM corrections")
    suspend fun getAll(): List<CorrectionEntity>

    @Query("SELECT * FROM corrections")
    fun observeAll(): Flow<List<CorrectionEntity>>

    @Query("DELETE FROM corrections WHERE packageName = :pkg")
    suspend fun deleteByPackage(pkg: String)

    @Query("DELETE FROM corrections WHERE toSpace = :spaceId")
    suspend fun deleteForSpace(spaceId: String)

    @Query("DELETE FROM corrections")
    suspend fun deleteAll()
}

@Dao
interface BehaviorDao {
    /** Decision 5: learned state expires after 180 days untouched. */
    @Query("DELETE FROM behavior WHERE updatedAt < :before")
    suspend fun deleteUntouchedBefore(before: Long): Int

    @Query("SELECT * FROM behavior WHERE packageName = :pkg AND sender = :sender")
    suspend fun get(pkg: String, sender: String): BehaviorEntity?

    @Upsert
    suspend fun upsert(entity: BehaviorEntity)

    @Query("SELECT * FROM behavior")
    suspend fun getAll(): List<BehaviorEntity>

    @Query("SELECT * FROM behavior ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BehaviorEntity>>

    @Query("UPDATE behavior SET suggestion = :answer WHERE packageName = :pkg AND sender = :sender")
    suspend fun setSuggestion(pkg: String, sender: String, answer: Int)

    @Query("DELETE FROM behavior")
    suspend fun deleteAll()

    @Query("DELETE FROM behavior WHERE packageName = :pkg AND sender = :sender")
    suspend fun delete(pkg: String, sender: String)
}

@Dao
interface ReminderDao {
    @Insert
    suspend fun insert(entity: ReminderEntity): Long

    /** Active = not cancelled. At most one per notification is kept active by the repository. */
    @Query("SELECT * FROM reminders WHERE cancelled = 0")
    fun observeActive(): Flow<List<ReminderEntity>>

    @Query("SELECT COUNT(*) || ':' || COALESCE(MAX(id),0) || ':' || COALESCE(MAX(remindAt),0) || ':' || COALESCE(SUM(remindAt <= :now),0) FROM reminders WHERE cancelled = 0")
    suspend fun inputStamp(now: Long): String

    @Query("SELECT * FROM reminders WHERE cancelled = 0")
    suspend fun getActive(): List<ReminderEntity>

    @Query("UPDATE reminders SET cancelled = 1 WHERE notificationId = :notificationId AND cancelled = 0")
    suspend fun cancelFor(notificationId: Long)

    /** Housekeeping: reminders whose notification is gone (retention or delete). */
    @Query("DELETE FROM reminders WHERE notificationId NOT IN (SELECT id FROM notifications)")
    suspend fun deleteOrphans()

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}

@Dao
interface RuleLogDao {
    @Insert
    suspend fun insertAll(entries: List<RuleLogEntity>)

    @Query("SELECT * FROM rule_log ORDER BY at DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 30): Flow<List<RuleLogEntity>>

    @Query("SELECT * FROM rule_log WHERE id = :id")
    suspend fun get(id: Long): RuleLogEntity?

    @Query("UPDATE rule_log SET undone = 1 WHERE id = :id")
    suspend fun markUndone(id: Long)

    @Query("DELETE FROM rule_log WHERE at < :before")
    suspend fun deleteBefore(before: Long)

    @Query("DELETE FROM rule_log")
    suspend fun deleteAll()
}

@Dao
interface UsageDao {
    @Insert
    suspend fun insertSessions(entries: List<UsageSessionEntity>)

    /** Re-reading from a cursor replaces what was stored from that point on (no duplicates). */
    @Query("DELETE FROM usage_sessions WHERE start >= :from")
    suspend fun deleteSessionsFrom(from: Long)

    @Query("SELECT * FROM usage_sessions WHERE `end` >= :from AND start < :to ORDER BY start")
    suspend fun sessionsBetween(from: Long, to: Long): List<UsageSessionEntity>

    @Query("DELETE FROM usage_sessions WHERE `end` < :before")
    suspend fun deleteSessionsBefore(before: Long)

    @Upsert
    suspend fun upsertDay(day: UsageDayEntity)

    @Query("DELETE FROM usage_app_days WHERE day = :day")
    suspend fun deleteAppDays(day: String)

    @Upsert
    suspend fun upsertAppDays(entries: List<UsageAppDayEntity>)

    @Query("SELECT * FROM usage_days ORDER BY day DESC LIMIT :limit")
    fun observeDays(limit: Int): Flow<List<UsageDayEntity>>

    @Query("SELECT * FROM usage_days ORDER BY day DESC")
    suspend fun getDays(): List<UsageDayEntity>

    @Query("SELECT * FROM usage_app_days WHERE day = :day ORDER BY foregroundMs DESC")
    fun observeAppDays(day: String): Flow<List<UsageAppDayEntity>>

    @Query("DELETE FROM usage_days WHERE day < :before")
    suspend fun deleteDaysBefore(before: String)

    /** Q-R2-1: one day's row, superseded by a re-cut at another zone's midnights (its time is counted in other days). */
    @Query("DELETE FROM usage_days WHERE day = :day")
    suspend fun deleteDay(day: String)

    @Query("DELETE FROM usage_app_days WHERE day < :before")
    suspend fun deleteAppDaysBefore(before: String)

    @Query("DELETE FROM usage_app_days")
    suspend fun deleteAllAppDays()

    @Query("SELECT * FROM usage_app_days WHERE day >= :from")
    suspend fun appDaysSince(from: String): List<UsageAppDayEntity>

    @Upsert
    suspend fun upsertBehaviourDay(day: BehaviourDayEntity)

    @Query("SELECT * FROM behaviour_days ORDER BY day DESC LIMIT :limit")
    fun observeBehaviourDays(limit: Int): Flow<List<BehaviourDayEntity>>

    @Query("SELECT * FROM behaviour_days ORDER BY day DESC")
    suspend fun getBehaviourDays(): List<BehaviourDayEntity>

    @Query("DELETE FROM behaviour_days WHERE day < :before")
    suspend fun deleteBehaviourDaysBefore(before: String)

    /** Q-R2-1: one day's rollup, with its superseded usage_days row (a day with no row has no rollup). */
    @Query("DELETE FROM behaviour_days WHERE day = :day")
    suspend fun deleteBehaviourDay(day: String)

    @Query("DELETE FROM behaviour_days")
    suspend fun deleteAllBehaviourDays()


    @Query("SELECT COUNT(*) FROM usage_sessions")
    suspend fun sessionCount(): Int

    @Query("DELETE FROM usage_sessions")
    suspend fun deleteAllSessions()

    @Query("DELETE FROM usage_days")
    suspend fun deleteAllDays()
}

/** Phase 3C: goals and experiments. */
@Dao
interface ChangeDao {
    @Insert
    suspend fun insertGoal(g: BehaviourGoalEntity): Long

    @Update
    suspend fun updateGoal(g: BehaviourGoalEntity)

    @Query("SELECT * FROM behaviour_goals ORDER BY createdAt DESC")
    fun observeGoals(): Flow<List<BehaviourGoalEntity>>

    @Query("SELECT * FROM behaviour_goals")
    suspend fun goals(): List<BehaviourGoalEntity>

    @Insert
    suspend fun insertExperiment(e: BehaviourExperimentEntity): Long

    @Update
    suspend fun updateExperiment(e: BehaviourExperimentEntity)

    @Query("SELECT * FROM behaviour_experiments WHERE id = :id")
    suspend fun experiment(id: Long): BehaviourExperimentEntity?

    @Query("SELECT * FROM behaviour_experiments ORDER BY createdAt DESC")
    fun observeExperiments(): Flow<List<BehaviourExperimentEntity>>

    @Query("SELECT * FROM behaviour_experiments")
    suspend fun experiments(): List<BehaviourExperimentEntity>

    @Query("UPDATE behaviour_experiments SET heldCount = heldCount + 1 WHERE id = :id")
    suspend fun countHeld(id: Long)

    @Query("DELETE FROM behaviour_goals")
    suspend fun deleteAllGoals()

    @Query("DELETE FROM behaviour_experiments")
    suspend fun deleteAllExperiments()
}

/** Phase 5A: the content-free ledger (events and per-source days). */
@Dao
interface LedgerDao {
    /** Decision 5: the content-free ledger, 90 days. */
    @Query("DELETE FROM event_ledger WHERE updatedAt < :before")
    suspend fun deleteEventsBefore(before: Long): Int

    /** Per-package rows (class B): 90 days. */
    @Query("DELETE FROM source_days WHERE isPerson = 0 AND day < :before")
    suspend fun deleteAppDaysBefore(before: String): Int

    /** Per-sender rows (class I, hashed): no longer than notification content; their labels go with them. */
    @Query("DELETE FROM source_days WHERE isPerson = 1 AND day < :before")
    suspend fun deletePersonDaysBefore(before: String): Int

    /** One per-sender row that is no longer a person under the entity boundary (re-derived from content Riyo still has). */
    @Query("DELETE FROM source_days WHERE isPerson = 1 AND day = :day AND source = :source")
    suspend fun deletePersonDay(day: String, source: String)

    /** Delete history: every per-sender row. */
    @Query("DELETE FROM source_days WHERE isPerson = 1")
    suspend fun clearPersonDays()

    @Query("SELECT * FROM event_ledger WHERE updatedAt >= :since ORDER BY updatedAt DESC")
    suspend fun eventsSince(since: Long): List<LedgerEventEntity>

    @Query("SELECT * FROM event_ledger WHERE updatedAt >= :since ORDER BY updatedAt DESC")
    fun observeEventsSince(since: Long): Flow<List<LedgerEventEntity>>

    @Insert
    suspend fun insertEvent(e: LedgerEventEntity): Long

    @Update
    suspend fun updateEvent(e: LedgerEventEntity)

    @Query("SELECT * FROM source_days WHERE day >= :since")
    suspend fun sourceDaysSince(since: String): List<SourceDayEntity>

    @Query("SELECT * FROM source_days WHERE day >= :since")
    fun observeSourceDaysSince(since: String): Flow<List<SourceDayEntity>>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertSourceDays(rows: List<SourceDayEntity>)

    @Query("DELETE FROM event_ledger")
    suspend fun clearEvents()

    @Query("DELETE FROM source_days")
    suspend fun clearSourceDays()
}

/** Life Tree storage. */
@Dao
interface LifeDao {
    /** Decision 5: Trio recognitions, 365 days. */
    @Query("DELETE FROM life_recognitions WHERE updatedAt < :before")
    suspend fun deleteRecognitionsUpdatedBefore(before: Long)

    @Query("SELECT * FROM life_days ORDER BY day")
    suspend fun days(): List<LifeDayEntity>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertDays(rows: List<LifeDayEntity>)

    @Query("SELECT * FROM life_snapshots ORDER BY day")
    suspend fun snapshots(): List<LifeSnapshotEntity>

    @Query("SELECT * FROM life_snapshots ORDER BY day")
    fun observeSnapshots(): Flow<List<LifeSnapshotEntity>>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshots(rows: List<LifeSnapshotEntity>)

    @Query("SELECT * FROM life_recognitions")
    suspend fun recognitions(): List<LifeRecognitionEntity>

    @Query("SELECT * FROM life_recognitions")
    fun observeRecognitions(): Flow<List<LifeRecognitionEntity>>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertRecognitions(rows: List<LifeRecognitionEntity>)

    @Query("DELETE FROM life_recognitions WHERE kind NOT IN (:keep)")
    suspend fun deleteRecognitionsExcept(keep: List<String>)

    @Query("SELECT * FROM step_hours WHERE hour >= :from AND hour < :to ORDER BY hour")
    suspend fun stepHours(from: Long, to: Long): List<StepHourEntity>

    @Query("INSERT OR IGNORE INTO step_hours (hour, steps) VALUES (:hour, 0)")
    suspend fun ensureStepHour(hour: Long)

    @Query("UPDATE step_hours SET steps = steps + :add WHERE hour = :hour")
    suspend fun addSteps(hour: Long, add: Int)

    @Query("DELETE FROM life_days WHERE day < :before")
    suspend fun deleteDaysBefore(before: String)

    @Query("DELETE FROM life_snapshots WHERE day < :before")
    suspend fun deleteSnapshotsBefore(before: String)

    @Query("DELETE FROM step_hours WHERE hour < :before")
    suspend fun deleteStepsBefore(before: Long)

    @Query("DELETE FROM life_days") suspend fun clearDays()
    @Query("DELETE FROM life_snapshots") suspend fun clearSnapshots()
    @Query("DELETE FROM life_recognitions") suspend fun clearRecognitions()
    @Query("DELETE FROM step_hours") suspend fun clearSteps()
}

/**
 * Life 4A people (Riyo Core People Directory since Gate 3) and their remembered dates (Lio). Every normal read returns
 * ACTIVE people only, and only dates of nobody or of an ACTIVE person: a sealed (PENDING_DELETION) person disappears from
 * every surface at once. Only the `sealed*` / `purge*` queries, used by Core's PersonPurge, see sealed rows.
 */
@Dao
interface PeopleDao {
    @Query("SELECT * FROM people WHERE lifecycle = 'ACTIVE' ORDER BY name COLLATE NOCASE")
    fun observePeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people WHERE lifecycle = 'ACTIVE' ORDER BY name COLLATE NOCASE")
    suspend fun people(): List<PersonEntity>

    @Query("SELECT * FROM people WHERE id = :id AND lifecycle = 'ACTIVE'")
    suspend fun person(id: Long): PersonEntity?

    @Insert
    suspend fun insertPerson(p: PersonEntity): Long

    @androidx.room.Update
    suspend fun updatePerson(p: PersonEntity)

    @Query("UPDATE people SET hidden = :hidden, updatedAt = :now WHERE id = :id AND lifecycle = 'ACTIVE'")
    suspend fun setHidden(id: Long, hidden: Boolean, now: Long): Int

    /** Seal: gone from every surface now, purged at [purgeAt]. Only an ACTIVE person can be sealed. */
    @Query("UPDATE people SET lifecycle = 'PENDING_DELETION', deletedAt = :now, purgeAt = :purgeAt, purgeAttempts = 0, updatedAt = :now WHERE id = :id AND lifecycle = 'ACTIVE'")
    suspend fun seal(id: Long, now: Long, purgeAt: Long): Int

    @Query("SELECT * FROM life_moments WHERE personId IS NULL OR personId IN (SELECT id FROM people WHERE lifecycle = 'ACTIVE')")
    fun observeMoments(): Flow<List<LifeMomentEntity>>

    @Query("SELECT * FROM life_moments WHERE personId IS NULL OR personId IN (SELECT id FROM people WHERE lifecycle = 'ACTIVE')")
    suspend fun moments(): List<LifeMomentEntity>

    @Query("SELECT * FROM life_moments WHERE id = :id")
    suspend fun moment(id: Long): LifeMomentEntity?

    @Insert
    suspend fun insertMoment(m: LifeMomentEntity): Long

    @androidx.room.Update
    suspend fun updateMoment(m: LifeMomentEntity)

    @Query("DELETE FROM life_moments WHERE id = :id")
    suspend fun deleteMoment(id: Long)

    @Query("DELETE FROM life_moments")
    suspend fun clearMoments()

    @Query("DELETE FROM people")
    suspend fun clearPeople()

    // ---------------------------------------------------------------- Core purge only

    @Query("SELECT id FROM people WHERE lifecycle = 'PENDING_DELETION' AND purgeAt <= :now ORDER BY id")
    suspend fun sealedDue(now: Long): List<Long>

    @Query("SELECT uid FROM people WHERE id = :id AND lifecycle = 'PENDING_DELETION'")
    suspend fun sealedUid(id: Long): String?

    @Query("SELECT COUNT(*) FROM people WHERE lifecycle = 'PENDING_DELETION'")
    fun observeSealedCount(): Flow<Int>

    /** Sealed people whose purge already failed at least once (Settings offers Retry). */
    @Query("SELECT COUNT(*) FROM people WHERE lifecycle = 'PENDING_DELETION' AND purgeAttempts > 0")
    fun observeStuckCount(): Flow<Int>

    @Query("UPDATE people SET purgeAttempts = purgeAttempts + 1 WHERE id = :id")
    suspend fun countPurgeAttempt(id: Long)

    @Query("DELETE FROM life_moments WHERE personId = :id")
    suspend fun purgeDatesOf(id: Long)

    @Query("DELETE FROM people WHERE id = :id AND lifecycle = 'PENDING_DELETION'")
    suspend fun purgePerson(id: Long)

    /**
     * Rows that still name this person (by id or uid); must be zero after a purge. P3-G1: includes their
     * "Not now" / "Not from this" choices (relationship_suggestion_suppressions). Signed RIO Amendment A (circles; the owner's
     * D2 Option 3 line, L2498 item 3): includes their circle memberships (rio_circle_members), which Rio deletes at (6A).
     */
    @Query("SELECT (SELECT COUNT(*) FROM people WHERE id = :id) + (SELECT COUNT(*) FROM life_moments WHERE personId = :id) + " +
        "(SELECT COUNT(*) FROM relationship_context WHERE personUid = :uid) + (SELECT COUNT(*) FROM moment_people WHERE personUid = :uid) + " +
        "(SELECT COUNT(*) FROM intention_people WHERE personUid = :uid) + (SELECT COUNT(*) FROM anchor_people WHERE personUid = :uid) + " +
        "(SELECT COUNT(*) FROM relationship_suggestion_suppressions WHERE personUid = :uid) + " +
        "(SELECT COUNT(*) FROM rio_circle_members WHERE personUid = :uid)")
    suspend fun referencesTo(id: Long, uid: String): Int
}

/** Gate 4, Lio: which people a Moment involved. Set only by the user's choice on the Moment. */
@Dao
interface MomentPeopleDao {
    /** Links of ACTIVE people only: a sealed (PENDING_DELETION) or purged person's links are unreadable at once (CC-5); the rows stay until the ordered purge. */
    @Query("SELECT * FROM moment_people WHERE personUid IN (SELECT uid FROM people WHERE lifecycle = 'ACTIVE')")
    fun observeAll(): Flow<List<MomentPersonEntity>>

    @Query("SELECT personUid FROM moment_people WHERE memoryId = :memoryId AND personUid IN (SELECT uid FROM people WHERE lifecycle = 'ACTIVE')")
    suspend fun peopleOf(memoryId: Long): List<String>

    @Query("SELECT memoryId FROM moment_people WHERE personUid = :uid")
    suspend fun momentsOf(uid: String): List<Long>

    @Query("SELECT COUNT(*) FROM moment_people WHERE memoryId = :memoryId")
    suspend fun count(memoryId: Long): Int

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun link(row: MomentPersonEntity)

    @Query("DELETE FROM moment_people WHERE memoryId = :memoryId AND personUid = :uid")
    suspend fun unlink(memoryId: Long, uid: String)

    @Query("DELETE FROM moment_people WHERE memoryId = :memoryId")
    suspend fun deleteOfMoment(memoryId: Long)

    @Query("DELETE FROM moment_people WHERE personUid = :uid")
    suspend fun deleteOfPerson(uid: String)

    @Query("DELETE FROM moment_people")
    suspend fun clear()
}

/** Gate 3, RIO: relationship context. Written only by explicit user actions (and removed by Core's purge). */
@Dao
interface RelationshipDao {
    @Query("SELECT * FROM relationship_context")
    fun observeAll(): Flow<List<RelationshipContextEntity>>

    @Query("SELECT * FROM relationship_context WHERE personUid = :uid")
    suspend fun get(uid: String): RelationshipContextEntity?

    @androidx.room.Upsert
    suspend fun upsert(c: RelationshipContextEntity)

    @Query("DELETE FROM relationship_context WHERE personUid = :uid")
    suspend fun delete(uid: String)

    @Query("DELETE FROM relationship_context")
    suspend fun clear()

    // ---------------------------------------------------------------- Gate 4: Relationship Intentions

    @Query("SELECT * FROM relationship_intentions ORDER BY createdAt")
    fun observeIntentions(): Flow<List<RelationshipIntentionEntity>>

    @Query("SELECT * FROM intention_people")
    fun observeIntentionPeople(): Flow<List<IntentionPersonEntity>>

    @Query("SELECT * FROM relationship_intentions WHERE id = :id")
    suspend fun intention(id: Long): RelationshipIntentionEntity?

    @Insert
    suspend fun insertIntention(i: RelationshipIntentionEntity): Long

    @Query("UPDATE relationship_intentions SET text = :text, editedAt = :now WHERE id = :id")
    suspend fun setIntentionText(id: Long, text: String, now: Long)

    @Query("UPDATE relationship_intentions SET status = :status, editedAt = :now WHERE id = :id")
    suspend fun setIntentionStatus(id: Long, status: String, now: Long)

    @Query("DELETE FROM relationship_intentions WHERE id = :id")
    suspend fun deleteIntention(id: Long)

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun linkIntention(row: IntentionPersonEntity)

    @Query("DELETE FROM intention_people WHERE intentionId = :id AND personUid = :uid")
    suspend fun unlinkIntention(id: Long, uid: String)

    @Query("DELETE FROM intention_people WHERE intentionId = :id")
    suspend fun deleteIntentionLinks(id: Long)

    @Query("SELECT intentionId FROM intention_people WHERE personUid = :uid")
    suspend fun intentionsOf(uid: String): List<Long>

    @Query("SELECT COUNT(*) FROM intention_people WHERE intentionId = :id")
    suspend fun intentionPeopleCount(id: Long): Int

    @Query("DELETE FROM intention_people")
    suspend fun clearIntentionLinks()

    @Query("DELETE FROM relationship_intentions")
    suspend fun clearIntentions()

    // ---------------------------------------------------------------- Gate 5: Rituals (code name: anchors)

    @Query("SELECT * FROM relationship_anchors")
    fun observeAnchors(): Flow<List<AnchorEntity>>

    @Query("SELECT * FROM anchor_people")
    fun observeAnchorPeople(): Flow<List<AnchorPersonEntity>>

    @Query("SELECT * FROM relationship_anchors WHERE id = :id")
    suspend fun anchor(id: Long): AnchorEntity?

    @Insert
    suspend fun insertAnchor(a: AnchorEntity): Long

    @androidx.room.Update
    suspend fun updateAnchor(a: AnchorEntity)

    @Query("UPDATE relationship_anchors SET archived = :archived, editedAt = :now WHERE id = :id")
    suspend fun setAnchorArchived(id: Long, archived: Boolean, now: Long)

    @Query("DELETE FROM relationship_anchors WHERE id = :id")
    suspend fun deleteAnchor(id: Long)

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun linkAnchor(row: AnchorPersonEntity)

    @Query("DELETE FROM anchor_people WHERE anchorId = :id AND personUid = :uid")
    suspend fun unlinkAnchor(id: Long, uid: String)

    @Query("DELETE FROM anchor_people WHERE anchorId = :id")
    suspend fun deleteAnchorLinks(id: Long)

    @Query("SELECT anchorId FROM anchor_people WHERE personUid = :uid")
    suspend fun anchorsOf(uid: String): List<Long>

    @Query("SELECT COUNT(*) FROM anchor_people WHERE anchorId = :id")
    suspend fun anchorPeopleCount(id: Long): Int

    @Query("DELETE FROM anchor_people")
    suspend fun clearAnchorLinks()

    @Query("DELETE FROM relationship_anchors")
    suspend fun clearAnchors()

    // ---------------------------------------------------------------- P3-G1: Relationship Suggestions (your choices only)

    @Query("SELECT * FROM relationship_suggestion_suppressions")
    fun observeSuggestionSuppressions(): Flow<List<RelationshipSuggestionSuppressionEntity>>

    @Query("SELECT * FROM relationship_suggestion_suppressions")
    suspend fun suggestionSuppressions(): List<RelationshipSuggestionSuppressionEntity>

    @androidx.room.Upsert
    suspend fun upsertSuggestionSuppression(s: RelationshipSuggestionSuppressionEntity)

    @Query("DELETE FROM relationship_suggestion_suppressions WHERE personUid = :personUid AND intentionUid = :intentionUid AND kind = :kind")
    suspend fun deleteSuggestionSuppression(personUid: String, intentionUid: String, kind: String)

    @Query("DELETE FROM relationship_suggestion_suppressions WHERE personUid = :personUid")
    suspend fun deleteSuggestionSuppressionsOfPerson(personUid: String)

    @Query("SELECT COUNT(*) FROM relationship_suggestion_suppressions WHERE personUid = :personUid")
    suspend fun suppressionCountOfPerson(personUid: String): Int

    @Query("DELETE FROM relationship_suggestion_suppressions WHERE intentionUid = :intentionUid")
    suspend fun deleteSuggestionSuppressionsOfIntention(intentionUid: String)

    @Query("DELETE FROM relationship_suggestion_suppressions WHERE intentionUid = :intentionUid AND personUid = :personUid")
    suspend fun deleteSuggestionSuppressionsOfPair(intentionUid: String, personUid: String)

    /** NOT_NOW ends on its date (on-date convention, P3-D67): removed once today >= untilLocalDate (ISO dates compare as text). */
    @Query("DELETE FROM relationship_suggestion_suppressions WHERE kind = 'NOT_NOW' AND untilLocalDate IS NOT NULL AND untilLocalDate <= :today")
    suspend fun deleteEndedNotNow(today: String)

    @Query("DELETE FROM relationship_suggestion_suppressions")
    suspend fun clearSuggestionSuppressions()

    // ---------------------------------------------------------------- Signed RIO Amendment A: circles (your own, by name only)
    // Every write is one user action on one row (or, for Delete, one circle with its memberships). No query replaces a whole set,
    // and nothing here orders, counts or reads a circle for anything but showing it (lists sort by name in the domain rules).

    @Query("SELECT * FROM rio_circles")
    fun observeCircles(): Flow<List<RioCircleEntity>>

    @Query("SELECT * FROM rio_circle_members")
    fun observeCircleMembers(): Flow<List<RioCircleMemberEntity>>

    @Query("SELECT * FROM rio_circles WHERE uid = :uid")
    suspend fun circle(uid: String): RioCircleEntity?

    /** The circle at [place] (1..6), if any. */
    @Query("SELECT * FROM rio_circles WHERE place = :place")
    suspend fun circleAt(place: Int): RioCircleEntity?

    @Insert
    suspend fun insertCircle(c: RioCircleEntity): Long

    @Query("UPDATE rio_circles SET name = :name, updatedAt = :now WHERE uid = :uid")
    suspend fun renameCircle(uid: String, name: String, now: Long): Int

    @Query("UPDATE rio_circles SET place = :place, updatedAt = :now WHERE uid = :uid")
    suspend fun setCirclePlace(uid: String, place: Int, now: Long): Int

    @Query("DELETE FROM rio_circles WHERE uid = :uid")
    suspend fun deleteCircle(uid: String): Int

    @Query("DELETE FROM rio_circle_members WHERE circleUid = :circleUid")
    suspend fun deleteMembersOfCircle(circleUid: String)

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun addToCircle(row: RioCircleMemberEntity): Long

    @Query("DELETE FROM rio_circle_members WHERE circleUid = :circleUid AND personUid = :personUid")
    suspend fun removeFromCircle(circleUid: String, personUid: String): Int

    @Query("SELECT COUNT(*) FROM rio_circle_members WHERE circleUid = :circleUid AND personUid = :personUid")
    suspend fun isInCircle(circleUid: String, personUid: String): Int

    /** Core's purge only, at (6A): every membership naming this person. */
    @Query("DELETE FROM rio_circle_members WHERE personUid = :personUid")
    suspend fun deleteCircleMembershipsOfPerson(personUid: String)

    /** Clear people and moments (C-Q6): every membership goes; the circles stay with their names and places. */
    @Query("DELETE FROM rio_circle_members")
    suspend fun clearCircleMemberships()
}

/** Lio: candidates and memories. */
@Dao
interface LioDao {
    /** Decision 5: candidates and their evidence never outlive notification content. */
    @Query("DELETE FROM lio_candidates WHERE start < :before OR expiresAt < :now")
    suspend fun deleteCandidatesBefore(before: Long, now: Long): Int

    @Query("SELECT * FROM lio_candidates WHERE state = 'CANDIDATE' ORDER BY `end` DESC")
    fun observeOpen(): Flow<List<LioCandidateEntity>>

    @Query("SELECT * FROM lio_candidates WHERE start >= :since")
    suspend fun candidatesSince(since: Long): List<LioCandidateEntity>

    @Query("SELECT * FROM lio_candidates WHERE id = :id")
    suspend fun candidate(id: Long): LioCandidateEntity?

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertCandidates(rows: List<LioCandidateEntity>): List<Long>

    @Update
    suspend fun updateCandidate(row: LioCandidateEntity)

    @Query("DELETE FROM lio_candidates WHERE state != 'CANDIDATE' AND updatedAt < :before")
    suspend fun pruneClosed(before: Long)

    @Query("SELECT * FROM lio_memories ORDER BY start DESC")
    fun observeMemories(): Flow<List<LioMemoryEntity>>

    @Query("SELECT * FROM lio_memories ORDER BY start DESC")
    suspend fun memories(): List<LioMemoryEntity>

    @Query("SELECT * FROM lio_memories WHERE id = :id")
    suspend fun memory(id: Long): LioMemoryEntity?

    @Insert
    suspend fun insertMemory(row: LioMemoryEntity): Long

    @Update
    suspend fun updateMemory(row: LioMemoryEntity)

    @Query("DELETE FROM lio_memories WHERE id = :id")
    suspend fun deleteMemory(id: Long)

    @Query("DELETE FROM lio_memories")
    suspend fun clearMemories()

    @Query("DELETE FROM lio_candidates")
    suspend fun clearCandidates()

    // ------------------------------------------------------------------ 2B-lite: your labels (user content)

    @Query("SELECT * FROM user_labels ORDER BY lastUsedAt DESC, id DESC")
    fun observeLabels(): Flow<List<UserLabelEntity>>

    @Query("SELECT * FROM user_labels ORDER BY lastUsedAt DESC, id DESC")
    suspend fun labels(): List<UserLabelEntity>

    @Query("SELECT * FROM user_labels WHERE kind = :kind AND textKey = :textKey")
    suspend fun labelByKey(kind: String, textKey: String): UserLabelEntity?

    @Query("SELECT * FROM user_labels WHERE id = :id")
    suspend fun label(id: Long): UserLabelEntity?

    @Insert
    suspend fun insertLabel(row: UserLabelEntity): Long

    @Query("UPDATE user_labels SET lastUsedAt = :at WHERE id = :id")
    suspend fun touchLabel(id: Long, at: Long)

    @Query("DELETE FROM user_labels WHERE id = :id")
    suspend fun deleteLabel(id: Long)

    @Query("DELETE FROM user_labels")
    suspend fun clearLabels()

    @Query("SELECT * FROM moment_labels")
    fun observeMomentLabels(): Flow<List<MomentLabelEntity>>

    @Query("SELECT * FROM moment_labels WHERE memoryId = :memoryId")
    suspend fun momentLabels(memoryId: Long): List<MomentLabelEntity>

    @Upsert
    suspend fun setMomentLabel(row: MomentLabelEntity)

    @Query("DELETE FROM moment_labels WHERE memoryId = :memoryId AND kind = :kind")
    suspend fun clearMomentLabel(memoryId: Long, kind: String)

    @Query("DELETE FROM moment_labels WHERE memoryId = :memoryId")
    suspend fun deleteLinksOfMemory(memoryId: Long)

    @Query("DELETE FROM moment_labels WHERE labelId = :labelId")
    suspend fun deleteLinksOfLabel(labelId: Long)

    @Query("DELETE FROM moment_labels")
    suspend fun clearMomentLabels()
}

/**
 * Signed Lio Stage 1A R7: stars, left-out marks, collections and their members. Every row points at a Moment by its uid;
 * nothing here reads or writes a Moment's words, labels or people, and nothing counts or ranks.
 */
@Dao
interface LioCentreDao {
    // ------------------------------------------------------------------ stars
    @Query("SELECT memoryUid FROM memory_star")
    fun observeStars(): Flow<List<String>>

    @Query("SELECT memoryUid FROM memory_star WHERE memoryUid = :uid")
    suspend fun starOf(uid: String): String?

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertStar(row: MemoryStarEntity)

    @Query("DELETE FROM memory_star WHERE memoryUid = :uid")
    suspend fun deleteStar(uid: String)

    @Query("DELETE FROM memory_star")
    suspend fun clearStars()

    // ------------------------------------------------------------------ left-out marks
    @Query("SELECT * FROM book_exclusion")
    fun observeExclusions(): Flow<List<BookExclusionEntity>>

    @Query("SELECT * FROM book_exclusion")
    suspend fun exclusions(): List<BookExclusionEntity>

    @Query("SELECT bookKey FROM book_exclusion WHERE memoryUid = :uid")
    suspend fun exclusionsOf(uid: String): List<String>

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertExclusion(row: BookExclusionEntity)

    @Query("DELETE FROM book_exclusion WHERE bookKey = :bookKey AND memoryUid = :uid")
    suspend fun deleteExclusion(bookKey: String, uid: String)

    @Query("DELETE FROM book_exclusion WHERE memoryUid = :uid")
    suspend fun deleteExclusionsOf(uid: String)

    @Query("DELETE FROM book_exclusion")
    suspend fun clearExclusions()

    // ------------------------------------------------------------------ collections (your order)
    @Query("SELECT * FROM `collection` ORDER BY position ASC, id ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM `collection` ORDER BY position ASC, id ASC")
    suspend fun collections(): List<CollectionEntity>

    @Query("SELECT * FROM `collection` WHERE id = :id")
    suspend fun collection(id: Long): CollectionEntity?

    @Insert
    suspend fun insertCollection(row: CollectionEntity): Long

    @Query("UPDATE `collection` SET name = :name WHERE id = :id")
    suspend fun renameCollection(id: Long, name: String)

    @Query("UPDATE `collection` SET position = :position WHERE id = :id")
    suspend fun placeCollection(id: Long, position: Int)

    @Query("DELETE FROM `collection` WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM `collection`")
    suspend fun clearCollections()

    // ------------------------------------------------------------------ members
    @Query("SELECT * FROM collection_member")
    fun observeMembers(): Flow<List<CollectionMemberEntity>>

    @Query("SELECT collectionId FROM collection_member WHERE memoryUid = :uid")
    suspend fun collectionsOf(uid: String): List<Long>

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertMember(row: CollectionMemberEntity)

    @Query("DELETE FROM collection_member WHERE collectionId = :collectionId AND memoryUid = :uid")
    suspend fun deleteMember(collectionId: Long, uid: String)

    @Query("DELETE FROM collection_member WHERE memoryUid = :uid")
    suspend fun deleteMembershipsOf(uid: String)

    @Query("DELETE FROM collection_member WHERE collectionId = :collectionId")
    suspend fun deleteMembersOf(collectionId: Long)

    @Query("DELETE FROM collection_member")
    suspend fun clearMembers()

    // ------------------------------------------------------------------ the Moment a mark points at (uid only)
    /** The uid of a stored, confirmed Moment, or null (a candidate is not a Moment: PC-Q1 membership, N14). */
    @Query("SELECT uid FROM lio_memories WHERE uid = :uid")
    suspend fun momentUid(uid: String): String?

    @Query("SELECT uid FROM lio_memories WHERE id = :id")
    suspend fun uidOfMoment(id: Long): String?
}

/** Contract v4 (Decision 9): liveness and unobserved intervals. */
@Dao
interface VisibilityDao {
    @Query("SELECT * FROM liveness WHERE id = 1")
    suspend fun liveness(): LivenessEntity?

    @Upsert
    suspend fun setLiveness(entity: LivenessEntity)

    @Query("SELECT * FROM blind_periods WHERE `end` IS NULL ORDER BY start DESC LIMIT 1")
    suspend fun openPeriod(): BlindPeriodEntity?

    @Insert
    suspend fun insertPeriod(entity: BlindPeriodEntity): Long

    @Update
    suspend fun updatePeriod(entity: BlindPeriodEntity)

    @Query("SELECT * FROM blind_periods WHERE start >= :since ORDER BY start DESC")
    suspend fun periodsSince(since: Long): List<BlindPeriodEntity>

    @Query("SELECT * FROM blind_periods WHERE start >= :since ORDER BY start DESC")
    fun observePeriodsSince(since: Long): kotlinx.coroutines.flow.Flow<List<BlindPeriodEntity>>

    /** MD-1 (owner, 26 Nov 2026): the hold-back's periods for Home, the widget and the shade: started, still open, or ended since [since]. */
    @Query("SELECT * FROM blind_periods WHERE start >= :since OR `end` IS NULL OR `end` >= :since ORDER BY start DESC")
    suspend fun holdBackPeriodsSince(since: Long): List<BlindPeriodEntity>

    @Query("SELECT * FROM blind_periods WHERE start >= :since OR `end` IS NULL OR `end` >= :since ORDER BY start DESC")
    fun observeHoldBackPeriodsSince(since: Long): kotlinx.coroutines.flow.Flow<List<BlindPeriodEntity>>

    @Query("SELECT * FROM blind_periods WHERE id = :id")
    suspend fun period(id: Long): BlindPeriodEntity?

    /**
     * The 30-day clean-up (Decision 5). MD-2 (owner, 26 Nov 2026): a gap still open (end IS NULL) is kept, and a closed one is
     * deleted by when it ENDED (end < [before]), not by when it began, so a long gap is kept until 30 days after it ended.
     */
    @Query("DELETE FROM blind_periods WHERE `end` IS NOT NULL AND `end` < :before")
    suspend fun deletePeriodsBefore(before: Long)
}
