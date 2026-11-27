package com.riyo.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/*
 * A22 (signed R1, R2, R3): the subscription and AutoPay records the OWNER chose to keep. User-owned data, in the one encrypted
 * database, never created without the owner's "Keep this" or a hand-made entry. EXACTLY the A22 field list and nothing else:
 * no message text, no sender, no app, no account digits, no reference. Days are local "YYYY-MM-DD" (no time of day); amounts are
 * paise. The three tables are listed in app/src/test/resources/mio/MioTableAllowList.json, which a test keeps equal to the schema.
 * Their limits (50 records, 6 payments each, 200 hashed dismissals) are enforced by MioRecurringRepository, never by deleting an
 * owner's data to make room (a seventh payment rolls off the oldest, a 201st dismissal rolls off the oldest, a 51st record is refused).
 */

@Entity(tableName = "mio_recurring", indices = [Index("merchantKey")])
data class MioRecurringEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val merchantKey: String,
    val inSubscriptions: Boolean,
    val autopayStatus: String,
    val autopayConfirmedDay: String?,
    val lastAutopayNoticeDay: String?,
    val currency: String,
    val typicalAmountMinor: Long,
    val intervalKind: String,
    val intervalProvenance: String?,
    val lifecycle: String,
    val lifecycleDay: String,
    val askedForCycleDay: String?,
    val provenance: String,
    val sourceKind: String?,
    val createdDay: String,
    val updatedDay: String,
)

@Entity(
    tableName = "mio_recurring_payments",
    indices = [Index(value = ["recordId", "payDay"]), Index(value = ["recordId", "evidenceKey"], unique = true)],
)
data class MioRecurringPaymentEntity(
    @PrimaryKey val id: String,
    val recordId: String,
    val payDay: String,
    val amountMinor: Long,
    val role: String,
    /** Temporary "may include a duplicate" marker; it goes with the entry, and its source key goes with the source alert. */
    val uncertain: Boolean,
    /** One-way key of the source alert (never the alert itself). Null once the alert is gone, and always null for an entry the owner added. */
    val evidenceKey: String?,
    /** OBSERVED (Riyo saw it) or HAND_ADDED (the owner typed it: "you added this"; it never counts toward the 3 observations). */
    val entrySource: String,
)

/** "Not a subscription" / Remove: a salted one-way key of the merchant and the day it was last matched ("touched"). Never the merchant. */
@Entity(tableName = "mio_recurring_dismissed")
data class MioRecurringDismissedEntity(
    @PrimaryKey val keyHash: String,
    val dismissedDay: String,
)

@Dao
interface MioRecurringDao {
    @Query("SELECT * FROM mio_recurring ORDER BY createdDay, id")
    fun observeRecords(): Flow<List<MioRecurringEntity>>
    @Query("SELECT * FROM mio_recurring ORDER BY createdDay, id")
    suspend fun records(): List<MioRecurringEntity>
    @Query("SELECT * FROM mio_recurring WHERE id = :id")
    suspend fun record(id: String): MioRecurringEntity?
    @Query("SELECT COUNT(*) FROM mio_recurring")
    suspend fun recordCount(): Int
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRecord(r: MioRecurringEntity)
    @Update
    suspend fun updateRecord(r: MioRecurringEntity)
    @Query("DELETE FROM mio_recurring WHERE id = :id")
    suspend fun deleteRecord(id: String)
    @Query("DELETE FROM mio_recurring")
    suspend fun deleteAllRecords()
    /** The one-time Q-I re-key (signed M5 R6 RK-2): only the key of one record moves; no other column. Returns how many rows changed. */
    @Query("UPDATE mio_recurring SET merchantKey = :key WHERE id = :id")
    suspend fun setMerchantKey(id: String, key: String): Int

    @Query("SELECT * FROM mio_recurring_payments ORDER BY recordId, payDay, id")
    fun observePayments(): Flow<List<MioRecurringPaymentEntity>>
    @Query("SELECT * FROM mio_recurring_payments WHERE recordId = :recordId ORDER BY payDay, id")
    suspend fun payments(recordId: String): List<MioRecurringPaymentEntity>
    @Query("SELECT * FROM mio_recurring_payments ORDER BY recordId, payDay, id")
    suspend fun allPayments(): List<MioRecurringPaymentEntity>
    @Query("SELECT COUNT(*) FROM mio_recurring_payments WHERE evidenceKey IS NOT NULL")
    suspend fun keyedPaymentCount(): Int
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(p: MioRecurringPaymentEntity)
    @Query("DELETE FROM mio_recurring_payments WHERE id = :id")
    suspend fun deletePayment(id: String)
    @Query("DELETE FROM mio_recurring_payments WHERE recordId = :recordId")
    suspend fun deletePaymentsOf(recordId: String)
    @Query("DELETE FROM mio_recurring_payments")
    suspend fun deleteAllPayments()
    @Query("UPDATE mio_recurring_payments SET evidenceKey = :key WHERE id = :id")
    suspend fun setEvidenceKey(id: String, key: String?)
    /** Orphan sweep: an entry without a record. A record is never removed by it. */
    @Query("DELETE FROM mio_recurring_payments WHERE recordId NOT IN (SELECT id FROM mio_recurring)")
    suspend fun deleteOrphanPayments(): Int

    @Query("SELECT * FROM mio_recurring_dismissed ORDER BY dismissedDay, keyHash")
    suspend fun dismissals(): List<MioRecurringDismissedEntity>
    @Query("SELECT COUNT(*) FROM mio_recurring_dismissed")
    suspend fun dismissalCount(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDismissal(d: MioRecurringDismissedEntity)
    @Query("DELETE FROM mio_recurring_dismissed WHERE keyHash = :keyHash")
    suspend fun deleteDismissal(keyHash: String)
    @Query("DELETE FROM mio_recurring_dismissed")
    suspend fun deleteAllDismissals()
    /** The "touch": only moves an existing row's day forward, never creates a row. Returns how many rows changed. */
    @Query("UPDATE mio_recurring_dismissed SET dismissedDay = :day WHERE keyHash = :keyHash AND dismissedDay < :day")
    suspend fun touchDismissal(keyHash: String, day: String): Int
}
