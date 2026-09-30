package com.riyo.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.riyoDataStore: DataStore<Preferences> by preferencesDataStore(name = "riyo_settings")

data class RiyoSettings(
    val onboardingDone: Boolean = false,
    val userName: String = "",
    /** Master switch. When off, the listener stays bound (Android controls that) but stores nothing. */
    val processingEnabled: Boolean = true,
    val retentionDays: Int = 7,
    /** Opt-in: remove NOISE notifications from the shade after they arrive. */
    val autoClearNoise: Boolean = false,
    val lastDigestSeenAt: Long = 0L,
    /**
     * Placeholder for the Phase 2 consent gate. Always false in this build: there is no
     * cloud AI code path and no INTERNET permission.
     */
    val cloudAiConsent: Boolean = false,
)

/** What the notification pipeline needs from settings (lets tests run without DataStore). */
fun interface SettingsSource {
    suspend fun current(): RiyoSettings
}

class SettingsRepository(private val context: Context) : SettingsSource {
    private object Keys {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val userName = stringPreferencesKey("user_name")
        val processingEnabled = booleanPreferencesKey("processing_enabled")
        val retentionDays = intPreferencesKey("retention_days")
        val autoClearNoise = booleanPreferencesKey("auto_clear_noise")
        val lastDigestSeenAt = longPreferencesKey("last_digest_seen_at")
    }

    val settings: Flow<RiyoSettings> = context.riyoDataStore.data.map { p ->
        RiyoSettings(
            onboardingDone = p[Keys.onboardingDone] ?: false,
            userName = p[Keys.userName] ?: "",
            processingEnabled = p[Keys.processingEnabled] ?: true,
            retentionDays = p[Keys.retentionDays] ?: 7,
            autoClearNoise = p[Keys.autoClearNoise] ?: false,
            lastDigestSeenAt = p[Keys.lastDigestSeenAt] ?: 0L,
        )
    }

    override suspend fun current(): RiyoSettings = settings.first()

    suspend fun setOnboardingDone(done: Boolean) = context.riyoDataStore.edit { it[Keys.onboardingDone] = done }
    suspend fun setUserName(name: String) = context.riyoDataStore.edit { it[Keys.userName] = name.trim().take(40) }
    suspend fun setProcessingEnabled(enabled: Boolean) = context.riyoDataStore.edit { it[Keys.processingEnabled] = enabled }
    suspend fun setRetentionDays(days: Int) = context.riyoDataStore.edit { it[Keys.retentionDays] = days.coerceIn(1, 30) }
    suspend fun setAutoClearNoise(enabled: Boolean) = context.riyoDataStore.edit { it[Keys.autoClearNoise] = enabled }
    suspend fun setLastDigestSeenAt(ts: Long) = context.riyoDataStore.edit { it[Keys.lastDigestSeenAt] = ts }
}
