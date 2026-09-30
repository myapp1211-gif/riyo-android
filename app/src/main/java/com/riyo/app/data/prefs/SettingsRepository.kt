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
    /**
     * Placeholder for the Phase 2 consent gate. Always false in this build: there is no
     * cloud AI code path and no INTERNET permission.
     */
    val cloudAiConsent: Boolean = false,
    /** Current attention mode, chosen by the user (no automatic switching). Survives restarts. */
    val mode: ModeContext = ModeContext.NORMAL,
    /** Optional: use contacts only to tell whether a sender is a saved contact. Off by default. */
    val useContacts: Boolean = false,
    /** The "tell Riyo who matters" prompt on Home was dismissed or completed. */
    val profilePromptDone: Boolean = false,
    /** Phase 3A: Behaviour measurement (Srio). Off until the user sets it up. */
    val behaviour: BehaviourSettings = BehaviourSettings(),
)

/** Behaviour & privacy (Phase 3A), plus where measurement has got to. All local. */
data class BehaviourSettings(
    /** Measure phone use (needs Android Usage access). Off by default. */
    val enabled: Boolean = false,
    /** Keep per-app detail; off = only daily totals are kept. */
    val perAppDetail: Boolean = true,
    /** Keep Behaviour history; off = only the last 2 days are kept. */
    val keepHistory: Boolean = true,
    /** Phase 3B control (notification → usage). Stored, not used yet. */
    val notificationAnalysis: Boolean = false,
    /** Read Android usage events from here next time (null = never collected). */
    val cursor: Long? = null,
    /** The earliest usage event Android returned: nothing before it counts as measured. */
    val firstMeasuredAt: Long? = null,
    /** When measurement last ran. */
    val lastCollectedAt: Long? = null,
    /** Which version of the measurement rules built the stored data (older = rebuilt from Android's records). */
    val measurementVersion: Int = 0,
)

/** What Behaviour measurement needs from settings (lets tests run without DataStore). */
interface BehaviourPrefs {
    suspend fun behaviour(): BehaviourSettings
    suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long)
    suspend fun resetProgress()
    suspend fun saveMeasurementVersion(v: Int)
}

/** What the notification pipeline needs from settings (lets tests run without DataStore). */
fun interface SettingsSource {
    suspend fun current(): RiyoSettings
}

/** @param store injectable so tests can use a temporary file; the app uses the single on-device store. */
class SettingsRepository(context: Context, private val store: DataStore<Preferences> = context.riyoDataStore) : SettingsSource, BehaviourPrefs {
    private object Keys {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val userName = stringPreferencesKey("user_name")
        val processingEnabled = booleanPreferencesKey("processing_enabled")
        val retentionDays = intPreferencesKey("retention_days")
        val autoClearNoise = booleanPreferencesKey("auto_clear_noise")
        val mode = stringPreferencesKey("attention_mode")
        val modeSince = longPreferencesKey("attention_mode_since")
        val modeSettings = stringSetPreferencesKey("attention_mode_spaces")
        val useContacts = booleanPreferencesKey("use_contacts")
        val profilePromptDone = booleanPreferencesKey("profile_prompt_done")
        val behaviourEnabled = booleanPreferencesKey("behaviour_enabled")
        val behaviourPerApp = booleanPreferencesKey("behaviour_per_app")
        val behaviourHistory = booleanPreferencesKey("behaviour_history")
        val behaviourNotifications = booleanPreferencesKey("behaviour_notifications")
        val usageCursor = longPreferencesKey("usage_cursor")
        val usageFirst = longPreferencesKey("usage_first_measured")
        val usageLast = longPreferencesKey("usage_last_collected")
        val usageVersion = intPreferencesKey("usage_measurement_version")
    }

    val settings: Flow<RiyoSettings> = store.data.map { p ->
        RiyoSettings(
            onboardingDone = p[Keys.onboardingDone] ?: false,
            userName = p[Keys.userName] ?: "",
            processingEnabled = p[Keys.processingEnabled] ?: true,
            retentionDays = p[Keys.retentionDays] ?: 7,
            autoClearNoise = p[Keys.autoClearNoise] ?: false,
            mode = ModeContext(
                mode = AttentionMode.fromName(p[Keys.mode]),
                since = p[Keys.modeSince] ?: 0L,
                settings = ModeSettings.decode(p[Keys.modeSettings]),
            ),
            useContacts = p[Keys.useContacts] ?: false,
            profilePromptDone = p[Keys.profilePromptDone] ?: false,
            behaviour = BehaviourSettings(
                enabled = p[Keys.behaviourEnabled] ?: false,
                perAppDetail = p[Keys.behaviourPerApp] ?: true,
                keepHistory = p[Keys.behaviourHistory] ?: true,
                notificationAnalysis = p[Keys.behaviourNotifications] ?: false,
                cursor = p[Keys.usageCursor],
                firstMeasuredAt = p[Keys.usageFirst],
                lastCollectedAt = p[Keys.usageLast],
                measurementVersion = p[Keys.usageVersion] ?: 0,
            ),
        )
    }

    override suspend fun current(): RiyoSettings = settings.first()

    suspend fun setOnboardingDone(done: Boolean) = store.edit { it[Keys.onboardingDone] = done }
    suspend fun setUserName(name: String) = store.edit { it[Keys.userName] = name.trim().take(40) }
    suspend fun setProcessingEnabled(enabled: Boolean) = store.edit { it[Keys.processingEnabled] = enabled }
    suspend fun setRetentionDays(days: Int) = store.edit { it[Keys.retentionDays] = days.coerceIn(1, 30) }
    suspend fun setAutoClearNoise(enabled: Boolean) = store.edit { it[Keys.autoClearNoise] = enabled }

    /** Switch mode. Returns true if it actually changed. Nothing else is touched. */
    suspend fun setMode(mode: AttentionMode, at: Long = System.currentTimeMillis()): Boolean {
        if (current().mode.mode == mode) return false
        store.edit {
            it[Keys.mode] = mode.name
            it[Keys.modeSince] = at
        }
        return true
    }

    suspend fun setUseContacts(enabled: Boolean) = store.edit { it[Keys.useContacts] = enabled }
    suspend fun setProfilePromptDone() = store.edit { it[Keys.profilePromptDone] = true }

    suspend fun setBehaviourEnabled(v: Boolean) = store.edit { it[Keys.behaviourEnabled] = v }
    suspend fun setBehaviourPerApp(v: Boolean) = store.edit { it[Keys.behaviourPerApp] = v }
    suspend fun setBehaviourHistory(v: Boolean) = store.edit { it[Keys.behaviourHistory] = v }
    suspend fun setBehaviourNotifications(v: Boolean) = store.edit { it[Keys.behaviourNotifications] = v }

    override suspend fun behaviour(): BehaviourSettings = current().behaviour

    override suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long) = store.edit {
        it[Keys.usageCursor] = cursor
        if (firstMeasuredAt != null) it[Keys.usageFirst] = firstMeasuredAt else it.remove(Keys.usageFirst)
        it[Keys.usageLast] = lastCollectedAt
    }.let { }

    override suspend fun saveMeasurementVersion(v: Int) = store.edit { it[Keys.usageVersion] = v }.let { }

    /** Clear Behaviour history also forgets how far measurement had got (it starts fresh). */
    override suspend fun resetProgress() = store.edit {
        it.remove(Keys.usageCursor); it.remove(Keys.usageFirst); it.remove(Keys.usageLast)
    }.let { }

    /** Mode adjustments in their stored form, for the setup backup. */
    suspend fun modeSettingsRaw(): Set<String> = store.data.first()[Keys.modeSettings].orEmpty()

    /** Adds a backup's mode adjustments; adjustments already set on this phone win. */
    suspend fun importModeSettings(stored: Set<String>) = store.edit { p ->
        val mine = ModeSettings.decode(p[Keys.modeSettings])
        val theirs = ModeSettings.decode(stored)
        val merged = theirs.overrides.entries.fold(mine) { acc, (mode, spaces) ->
            spaces.entries.fold(acc) { a, (space, t) -> if (a.isAdjusted(mode, space)) a else a.with(mode, space, t) }
        }
        p[Keys.modeSettings] = merged.encode()
    }

    /** Adjust (or with null, reset) how [mode] treats one Space. */
    suspend fun setSpaceTreatment(mode: AttentionMode, spaceId: String, treatment: SpaceTreatment?) = store.edit { p ->
        p[Keys.modeSettings] = ModeSettings.decode(p[Keys.modeSettings]).with(mode, spaceId, treatment).encode()
    }
}
