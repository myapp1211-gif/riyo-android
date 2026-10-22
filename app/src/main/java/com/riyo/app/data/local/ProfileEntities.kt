package com.riyo.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Contract v1.9: your profile, one row, inside the encrypted database (never in plain settings files). Covered by Erase
 * Everything with every other table.
 */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    val name: String,
    /** 0 = no date of birth was given (it is optional). Month and day are then 0 too. */
    val birthYear: Int,
    val birthMonth: Int,
    val birthDay: Int,
    /** Retired (hardening D-1): email is no longer collected. The column stays so the schema does not change (Room v30/v31 are reserved); it is always empty. */
    val email: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface ProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun observe(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun get(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(p: UserProfileEntity)

    @Query("DELETE FROM user_profile")
    suspend fun clear()

    /** One-time upgrade cleanup (hardening D-1): any email saved by an earlier version is blanked. Idempotent; touches only rows that still hold one. */
    @Query("UPDATE user_profile SET email = '' WHERE email != ''")
    suspend fun blankEmail(): Int
}
