package com.riyo.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.ModeSettings
import com.riyo.app.domain.model.SpaceTreatment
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
    /** Current attention mode, chosen by the user (no automatic switching). Survives restarts. */
    val mode: ModeContext = ModeContext.NORMAL,
)

/** What the notification pipeline needs from settings (lets tests run without DataStore). */
fun interface SettingsSource {
    suspend fun current(): RiyoSettings
}

/** @param store injectable so tests can use a temporary file; the app uses the single on-device store. */
class SettingsRepository(context: Context, private val store: DataStore<Preferences> = context.riyoDataStore) : SettingsSource {
    private object Keys {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val userName = stringPreferencesKey("user_name")
        val processingEnabled = booleanPreferencesKey("processing_enabled")
        val retentionDays = intPreferencesKey("retention_days")
        val autoClearNoise = booleanPreferencesKey("auto_clear_noise")
        val lastDigestSeenAt = longPreferencesKey("last_digest_seen_at")
        val mode = stringPreferencesKey("attention_mode")
        val modeSince = longPreferencesKey("attention_mode_since")
        val modeSettings = stringSetPreferencesKey("attention_mode_spaces")
    }

    val settings: Flow<RiyoSettings> = store.data.map { p ->
        RiyoSettings(
            onboardingDone = p[Keys.onboardingDone] ?: false,
            userName = p[Keys.userName] ?: "",
            processingEnabled = p[Keys.processingEnabled] ?: true,
            retentionDays = p[Keys.retentionDays] ?: 7,
            autoClearNoise = p[Keys.autoClearNoise] ?: false,
            lastDigestSeenAt = p[Keys.lastDigestSeenAt] ?: 0L,
            mode = ModeContext(
                mode = AttentionMode.fromName(p[Keys.mode]),
                since = p[Keys.modeSince] ?: 0L,
                settings = ModeSettings.decode(p[Keys.modeSettings]),
            ),
        )
    }

    override suspend fun current(): RiyoSettings = settings.first()

    suspend fun setOnboardingDone(done: Boolean) = store.edit { it[Keys.onboardingDone] = done }
    suspend fun setUserName(name: String) = store.edit { it[Keys.userName] = name.trim().take(40) }
    suspend fun setProcessingEnabled(enabled: Boolean) = store.edit { it[Keys.processingEnabled] = enabled }
    suspend fun setRetentionDays(days: Int) = store.edit { it[Keys.retentionDays] = days.coerceIn(1, 30) }
    suspend fun setAutoClearNoise(enabled: Boolean) = store.edit { it[Keys.autoClearNoise] = enabled }
    suspend fun setLastDigestSeenAt(ts: Long) = store.edit { it[Keys.lastDigestSeenAt] = ts }

    /** Switch mode. Returns true if it actually changed. Nothing else is touched. */
    suspend fun setMode(mode: AttentionMode, at: Long = System.currentTimeMillis()): Boolean {
        if (current().mode.mode == mode) return false
        store.edit {
            it[Keys.mode] = mode.name
            it[Keys.modeSince] = at
        }
        return true
    }

    /** Adjust (or with null, reset) how [mode] treats one Space. */
    suspend fun setSpaceTreatment(mode: AttentionMode, spaceId: String, treatment: SpaceTreatment?) = store.edit { p ->
        p[Keys.modeSettings] = ModeSettings.decode(p[Keys.modeSettings]).with(mode, spaceId, treatment).encode()
    }
}
