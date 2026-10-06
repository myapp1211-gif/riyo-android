package com.riyo.app.data.repository

import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UserProfileEntity
import com.riyo.app.domain.profile.ProfileRules
import com.riyo.app.domain.profile.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Contract v1.9: your profile, on this phone only. Never logged, never in evidence, Diagnostics, Tio or the Mirror. */
class ProfileRepository(private val db: RiyoDatabase) {
    private val dao get() = db.profile()

    fun observe(): Flow<UserProfile?> = dao.observe().map { it?.toDomain() }

    suspend fun current(): UserProfile? = dao.get()?.toDomain()

    /** Saves only a valid profile; returns false (and stores nothing) otherwise. */
    suspend fun save(name: String, birth: LocalDate, email: String, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): Boolean {
        if (ProfileRules.problems(name, birth, email, today).isNotEmpty()) return false
        val p = ProfileRules.clean(name, birth, email)
        val created = dao.get()?.createdAt ?: now
        dao.put(UserProfileEntity(name = p.name, birthYear = p.birth.year, birthMonth = p.birth.monthValue, birthDay = p.birth.dayOfMonth,
            email = p.email, createdAt = created, updatedAt = now))
        return true
    }

    private fun UserProfileEntity.toDomain(): UserProfile? =
        runCatching { UserProfile(name, LocalDate.of(birthYear, birthMonth, birthDay), email) }.getOrNull()
}
