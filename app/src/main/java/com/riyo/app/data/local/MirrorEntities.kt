package com.riyo.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/*
 * Phase 2C-1 Life Mirror storage (docs/PHASE2C1_PLAN.md). Statements carry rendered template text and numbers only, and
 * point at their evidence through a 2A DERIVED_FROM link; a statement whose evidence is gone is deleted (R2), and the
 * week remembers that it happened (M2b). Erase Everything clears every table here (Freeze §30).
 */

/** One generated week. [paramsVersion] / [ruleVersion] are pinned at first generation (M2a). */
@Entity(tableName = "mirror_weeks")
data class MirrorWeekEntity(
    /** The week's Monday, ISO yyyy-MM-dd. */
    @PrimaryKey val weekStart: String,
    val zone: String,
    val ruleVersion: Int,
    val paramsVersion: Int,
    val generatedAt: Long,
    /** Statements removed because their evidence expired, was deleted or revoked (M2b line). */
    val expiredStatements: Int = 0,
)

/** One selected statement. Identity = (template, version, week, evidence ids) (Freeze §28.4). */
@Entity(tableName = "mirror_statements", indices = [androidx.room.Index("weekStart")])
data class MirrorStatementEntity(
    @PrimaryKey val id: String,
    val weekStart: String,
    val template: String,
    val templateVersion: Int,
    val rank: Int,
    val text: String,
    val why: String,
    /** `;`-separated evidence ids. */
    val evidenceIds: String,
    val linkId: String?,
    /** ACTIVE or NOT_TRUE. */
    val state: String,
    val createdAt: Long,
)

/** "Not true" on one template in one week (Freeze §21). */
@Entity(tableName = "mirror_not_true", primaryKeys = ["template", "weekStart"])
data class MirrorNotTrueEntity(val template: String, val weekStart: String, val at: Long)

/** A template the user switched off by repeated "Not true" (P11); reversible from Learned. */
@Entity(tableName = "mirror_template_off")
data class MirrorTemplateOffEntity(@PrimaryKey val template: String, val since: Long)

/** The optional reflection note for one week. User content: stored and shown back, never read by anything else (Freeze §22). */
@Entity(tableName = "mirror_notes")
data class MirrorNoteEntity(@PrimaryKey val weekStart: String, val text: String, val updatedAt: Long)

@Dao
interface MirrorDao {
    @Query("SELECT * FROM mirror_weeks WHERE weekStart = :weekStart")
    suspend fun week(weekStart: String): MirrorWeekEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWeek(row: MirrorWeekEntity): Long

    @Query("UPDATE mirror_weeks SET expiredStatements = expiredStatements + :n WHERE weekStart = :weekStart")
    suspend fun addExpired(weekStart: String, n: Int)

    @Query("SELECT * FROM mirror_statements WHERE weekStart = :weekStart ORDER BY rank")
    suspend fun statements(weekStart: String): List<MirrorStatementEntity>

    @Query("SELECT * FROM mirror_statements")
    suspend fun allStatements(): List<MirrorStatementEntity>

    @Query("SELECT * FROM mirror_statements WHERE id = :id")
    suspend fun statement(id: String): MirrorStatementEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStatement(row: MirrorStatementEntity): Long

    @Query("UPDATE mirror_statements SET state = :state WHERE id = :id")
    suspend fun setState(id: String, state: String)

    @Query("DELETE FROM mirror_statements WHERE id = :id")
    suspend fun deleteStatement(id: String)

    @Upsert
    suspend fun putNotTrue(row: MirrorNotTrueEntity)

    @Query("SELECT COUNT(DISTINCT weekStart) FROM mirror_not_true WHERE template = :template")
    suspend fun notTrueWeeks(template: String): Int

    @Query("DELETE FROM mirror_not_true WHERE template = :template")
    suspend fun clearNotTrue(template: String)

    @Upsert
    suspend fun switchOff(row: MirrorTemplateOffEntity)

    @Query("DELETE FROM mirror_template_off WHERE template = :template")
    suspend fun switchOn(template: String)

    @Query("SELECT * FROM mirror_template_off ORDER BY since")
    fun observeOff(): Flow<List<MirrorTemplateOffEntity>>

    @Query("SELECT * FROM mirror_template_off")
    suspend fun off(): List<MirrorTemplateOffEntity>

    @Query("SELECT * FROM mirror_notes WHERE weekStart = :weekStart")
    suspend fun note(weekStart: String): MirrorNoteEntity?

    @Upsert
    suspend fun putNote(row: MirrorNoteEntity)

    @Query("DELETE FROM mirror_notes WHERE weekStart = :weekStart")
    suspend fun deleteNote(weekStart: String)
}
