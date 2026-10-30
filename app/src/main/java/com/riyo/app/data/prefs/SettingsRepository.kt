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
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.SecretBox
import androidx.datastore.preferences.preferencesDataStore
import com.riyo.app.domain.behaviour.ModeHistory
import com.riyo.app.domain.behaviour.ModePeriod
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
    /** What Android last told Riyo about its Quick Settings tile (Android has no query for the panel). */
    val tileKnown: com.riyo.app.domain.shortcuts.TileKnown = com.riyo.app.domain.shortcuts.TileKnown.UNKNOWN,
    /** Phase 3A: Behaviour measurement (Srio). Off until the user sets it up. */
    val behaviour: BehaviourSettings = BehaviourSettings(),
    /** Phase 3D: SYSTEM (follow the phone), LIGHT or DARK. */
    val themeMode: String = "SYSTEM",
    /** Phase 4: when the user last left Home ("since you last looked"). 0 = never. */
    val lastSeenAt: Long = 0L,
    /** DIO PROTOTYPE (freeze): when the user last left the Dio landing ("changes since you last looked"). 0 = never. */
    val dioLastLookedAt: Long = 0L,
    /**
     * D-8 (OWNER-D8-1017): the instant Riyo FIRST confirmed the notification listener connected on this install ("watching
     * since at least this moment"). 0 = not recorded = UNKNOWN. Write-once; for installs that predate this version it is the
     * first connect after the update, never inferred from install time, stored notifications or gap records. Used ONLY to
     * mark where Riyo's observable timeline begins; never for analytics, history or learning.
     */
    val observingSince: Long = 0L,
    /** Phase 4: "Riyo noticed" suggestions the user said "Not now" to (by key). */
    val noticedDeclined: Set<String> = emptySet(),
    /** "Same bill?" answers: hashed pair key → true (one bill) / false (two). Sealed; expire after 180 days untouched. */
    val billLinks: Map<String, Boolean> = emptyMap(),
    /** Before A14: the apps sent straight to Riyo one by one. V4 Amendment A14 rev 4 §2.1: no longer a control; kept as stored. */
    val riyoOnlyApps: Set<String> = emptySet(),
    /** Before A14: missed calls relayed too. A14 rev 4 §2.1: missed calls move; kept readable, no longer a control. */
    val relayMissedCalls: Boolean = false,
    /**
     * A14 rev 4 §2.9 / §2.3: the switch-on moment (the user acknowledged the one-time notice), or null = not switched on:
     * nothing moves.
     */
    val relayOnSince: Long? = null,
    /** Contract V4 Decision 1-A (owner, 2026-10-05): Pull mode. Every app is relayed except [pullExceptions]; off by default. */
    val pullMode: Boolean = false,
    /** Apps Pull mode leaves alone (their notifications stay on the phone as posted). */
    val pullExceptions: Set<String> = emptySet(),
    /** Habits and patterns you told Riyo to forget (by key): never shown or used again. */
    val forgottenLearning: Set<String> = emptySet(),
    /** Erase everything (Decision 6): capture stays off until onboarding is completed again. */
    val captureLocked: Boolean = false,
    /** Reset learning: explicit evidence before this moment no longer teaches. */
    val learningResetAt: Long = 0L,
    /** Decision 10: "Hide names on Home" (and every collapsed card). */
    val hideNames: Boolean = false,
    /** Phase 4F: the optional calm summary (off until the user turns it on), and its hours. */
    val digestEnabled: Boolean = false,
    val digestHours: List<Int> = emptyList(),
    /** Phase 5D: Flow Guard (off until the user turns it on), and how many it held today. */
    val flowGuard: Boolean = false,
    val flowHeldDay: String = "",
    val flowHeldCount: Int = 0,
    /** Life Tree: an optional rounded place for the real sun, optional birth year, optional steps, and the tree's seed. */
    val lifeLat: Double? = null,
    val lifeLon: Double? = null,
    val birthYear: Int? = null,
    val stepsEnabled: Boolean = false,
    /** Life 4A: a gentle alert on the day of a moment you remembered (on; per-moment and global off). */
    val momentAlerts: Boolean = false,
    /** Gate 5 (RIO Rituals AN-2): the quiet "Coming up" on the Rio tab. Default on; when off it never appears. */
    val ritualsComingUp: Boolean = true,
    /** P3-G1 (RIO A6, P3-D65/D68): the global "Relationship suggestions" switch. Default OFF; nothing surfaces until you turn it on. */
    val relationshipSuggestions: Boolean = false,
    /** Contract v1.9: your own birthday, the night before and on the day (owner decision: on). */
    val birthdayReminders: Boolean = true,
    /** Pilot: a random id for this install (no device identifier) and an optional name on reports. */
    /** Lio: off until the user turns it on; then each signal can be switched off. */
    val lioEnabled: Boolean = false,
    val lioPayments: Boolean = true,
    val lioIdle: Boolean = true,
    val lioCalendar: Boolean = false,
    val pilotId: String = "",
    val pilotName: String = "",
    val lifeSeed: Long = 0L,
    val lastStepCount: Long = -1L,
    /** A19 Contacts only: the switch, its end time and "include starred contacts" (three plain keys), and the user's own sealed list. */
    val contactsOnly: com.riyo.app.domain.engine.ContactsOnlyConfig = com.riyo.app.domain.engine.ContactsOnlyConfig(),
    val allowedContacts: List<com.riyo.app.domain.engine.AllowedPerson> = emptyList(),
    /** The one-time Do Not Disturb guide was handled (sealed with the list). */
    val contactsOnlyGuideSeen: Boolean = false,
    /** The timer choice last used (the Quick Settings tile switches on with it; sealed with the list). */
    val contactsOnlyLastChoice: com.riyo.app.domain.engine.TimerChoice = com.riyo.app.domain.engine.TimerChoice.DEFAULT,
) {
    /**
     * A14 rev 4 §2.1: after the switch-on Riyo moves every collected app's notifications ("Don't collect" apps are never
     * collected, so never reach here); before it, none. There is no per-app switch; Pull mode and its exceptions are moot.
     */
    @Suppress("UNUSED_PARAMETER")
    fun relayCovers(pkg: String): Boolean = relayOnSince != null
    /** Relay is switched on. */
    val relayActive: Boolean get() = relayOnSince != null
    /** A14 §2.3: an original posted (or re-posted) at [postedAt] came before the switch-on and is left alone. */
    fun postedBeforeRelayOn(postedAt: Long): Boolean = relayOnSince?.let { postedAt < it } ?: false
}

/** Behaviour & privacy (Phase 3A), plus where measurement has got to. All local. */
data class BehaviourSettings(
    /** Measure phone use (needs Android Usage access). Off by default. */
    val enabled: Boolean = false,
    /** Keep per-app detail; off = only daily totals are kept. */
    val perAppDetail: Boolean = true,
    /** Keep Behaviour history; off = only the last 2 days are kept. */
    val keepHistory: Boolean = true,
    /** Srio may relate app opens to that app's notifications (timing only; off by default). */
    val notificationAnalysis: Boolean = false,
    /** Read Android usage events from here next time (null = never collected). */
    val cursor: Long? = null,
    /** The earliest usage event Android returned: nothing before it counts as measured. */
    val firstMeasuredAt: Long? = null,
    /** When measurement last ran. */
    val lastCollectedAt: Long? = null,
    /** Which version of the measurement rules built the stored data (older = rebuilt from Android's records). */
    val measurementVersion: Int = 0,
    /** What you said an app is for (package → category name). Beats anything Riyo infers. */
    val appCategories: Map<String, String> = emptyMap(),
    /** Pattern prompts you answered "Not now" to (pattern key → hidden until). */
    val patternsHidden: Map<String, Long> = emptyMap(),
    /** Phase 3C: Riyo may suggest experiments (only from patterns with evidence). */
    val allowSuggestions: Boolean = true,
    /** Phase 3C: Riyo may hold low-priority notifications for experiments you approved. Off by default. */
    val allowHold: Boolean = false,
    /** Phase 3C: how long a new experiment runs, unless you choose otherwise. */
    val experimentDays: Int = 7,
    /** Phase 3C: your preferred quiet and focus periods (start hour to end hour), used as defaults. */
    val quietWindow: Pair<Int, Int>? = null,
    val focusWindow: Pair<Int, Int>? = null,
    /** Phase 3C: show an active experiment on Home (off by default: Riyo shouldn't pull you back in). */
    val homeInsights: Boolean = false,
    /** Phase 3C: what Riyo learned from your explicit answers to suggestions. */
    val memory: com.riyo.app.domain.behaviour.SuggestionMemory = com.riyo.app.domain.behaviour.SuggestionMemory(),
)

/** What Behaviour measurement needs from settings (lets tests run without DataStore). */
interface BehaviourPrefs {
    suspend fun behaviour(): BehaviourSettings
    suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long)
    suspend fun resetProgress()
    suspend fun saveMeasurementVersion(v: Int)
    /** Attention-mode periods up to [now] (Phase 3B focus measurement); null = not recorded. */
    suspend fun modeHistory(now: Long): ModeHistory? = null
}

/** What the notification pipeline needs from settings (lets tests run without DataStore). */
fun interface SettingsSource {
    suspend fun current(): RiyoSettings
}

enum class AllowedAdd { ADDED, MERGED, LIMIT_REACHED }

/** @param store injectable so tests can use a temporary file; the app uses the single on-device store. */
class SettingsRepository(context: Context, private val store: DataStore<Preferences> = context.riyoDataStore) : SettingsSource, BehaviourPrefs {
    /**
     * Every preference write goes through here. A write that fails on disk (full storage, a locked file)
     * is dropped, never thrown: a preference must not crash the screen that saved it. Cancellation still
     * propagates. Nothing about the value is logged.
     */
    private suspend fun write(block: suspend (androidx.datastore.preferences.core.MutablePreferences) -> Unit): Preferences? = try {
        store.edit(block).also { memo.retain(SEALED_KEYS.map { k -> it[k] }) }
    } catch (e: java.io.IOException) {
        android.util.Log.w("Riyo", "settings write failed: ${e.javaClass.simpleName}")
        null
    }

    private object Keys {
        // Contract v4 Decision 7: S / I / D values, sealed by SecretBox ("e_" keys; the plaintext keys below are migrated away).
        val eUserName = stringPreferencesKey("e_user_name")
        val ePilotName = stringPreferencesKey("e_pilot_name")
        val eLifeLat = stringPreferencesKey("e_life_lat")
        val eLifeLon = stringPreferencesKey("e_life_lon")
        val eDeclined = stringPreferencesKey("e_noticed_declined")
        val eForgotten = stringPreferencesKey("e_forgotten_learning")
        val eMemory = stringPreferencesKey("e_suggestion_memory")
        val eBillLinks = stringPreferencesKey("e_bill_links")
        /** A19: the allowed list (contact key + name per person) and two small flags, one SecretBox-sealed value. */
        val eAllowedContacts = stringPreferencesKey("e_allowed_contacts")
        val contactsOnly = booleanPreferencesKey("contacts_only")
        val contactsOnlyUntil = longPreferencesKey("contacts_only_until")
        val contactsOnlyStarred = booleanPreferencesKey("contacts_only_starred")
        /** Erase everything (Decision 6): no capture until onboarding is completed again. */
        val captureLocked = booleanPreferencesKey("capture_locked")
        /** Reset learning (Decision 6): evidence before this moment no longer teaches. */
        val learningResetAt = longPreferencesKey("learning_reset_at")
        val hideNames = booleanPreferencesKey("hide_names_home")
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
        val ingestFailedDay = stringPreferencesKey("ingest_failed_day")
        val ingestFailedCount = intPreferencesKey("ingest_failed_count")
        val qsTileState = stringPreferencesKey("qs_tile_state")
        val behaviourEnabled = booleanPreferencesKey("behaviour_enabled")
        val behaviourPerApp = booleanPreferencesKey("behaviour_per_app")
        val behaviourHistory = booleanPreferencesKey("behaviour_history")
        val behaviourNotifications = booleanPreferencesKey("behaviour_notifications")
        val usageCursor = longPreferencesKey("usage_cursor")
        val usageFirst = longPreferencesKey("usage_first_measured")
        val usageLast = longPreferencesKey("usage_last_collected")
        val usageVersion = intPreferencesKey("usage_measurement_version")
        val appCategories = stringSetPreferencesKey("behaviour_app_categories")
        val patternsHidden = stringSetPreferencesKey("behaviour_patterns_hidden")
        val modeHistory = stringSetPreferencesKey("mode_history")
        val modeHistorySince = longPreferencesKey("mode_history_since")
        val allowSuggestions = booleanPreferencesKey("behaviour_allow_suggestions")
        val themeMode = stringPreferencesKey("theme_mode")
        val allowHold = booleanPreferencesKey("behaviour_allow_hold")
        val experimentDays = intPreferencesKey("behaviour_experiment_days")
        val quietWindow = stringPreferencesKey("behaviour_quiet_window")
        val focusWindow = stringPreferencesKey("behaviour_focus_window")
        val homeInsights = booleanPreferencesKey("behaviour_home_insights")
        val suggestionMemory = stringSetPreferencesKey("behaviour_suggestion_memory")
        val lastSeenAt = longPreferencesKey("home_last_seen_at")
        /** DIO PROTOTYPE (freeze, OWNER-DIO-DESIGN-FREEZE-1015): operational, content-free; disclosed in DataInventory. */
        val dioLastLookedAt = longPreferencesKey("dio_last_looked_at")
        /** D-8: operational, content-free; disclosed in DataInventory; removed by Erase everything. */
        val observingSince = longPreferencesKey("observing_since")
        val noticedDeclined = stringSetPreferencesKey("noticed_declined")
        val riyoOnlyApps = stringSetPreferencesKey("riyo_only_apps")
        /** A14 §2.9: when the one-time relay notice was acknowledged (the switch-on moment). Absent = not yet. */
        val relayOnAt = longPreferencesKey("relay_default_on_at")
        /** Removed in Contract v4 (relay is per app only); deleted by the migration. */
        val relayAllRetired = booleanPreferencesKey("relay_all")
        val relayMissedCalls = booleanPreferencesKey("relay_missed_calls")
        val pullMode = booleanPreferencesKey("pull_mode")
        val pullExceptions = stringSetPreferencesKey("pull_exceptions")
        val forgottenLearning = stringSetPreferencesKey("forgotten_learning")
        val digestEnabled = booleanPreferencesKey("digest_enabled")
        val digestHours = stringPreferencesKey("digest_hours")
        val flowGuard = booleanPreferencesKey("flow_guard")
        val flowHeldDay = stringPreferencesKey("flow_held_day")
        val flowHeldCount = intPreferencesKey("flow_held_count")
        val lifeLat = stringPreferencesKey("life_lat")
        val lifeLon = stringPreferencesKey("life_lon")
        val birthYear = intPreferencesKey("life_birth_year")
        val stepsEnabled = booleanPreferencesKey("life_steps_enabled")
        val momentAlerts = booleanPreferencesKey("moment_alerts")
        val ritualsComingUp = booleanPreferencesKey("rituals_coming_up")
        val relationshipSuggestions = booleanPreferencesKey("relationship_suggestions")
        val birthdayReminders = booleanPreferencesKey("birthday_reminders")
        val lioEnabled = booleanPreferencesKey("lio_enabled")
        val lioPayments = booleanPreferencesKey("lio_payments")
        val lioIdle = booleanPreferencesKey("lio_idle")
        val lioCalendar = booleanPreferencesKey("lio_calendar")
        val pilotId = stringPreferencesKey("pilot_id")
        val pilotName = stringPreferencesKey("pilot_name")
        val lifeSeed = longPreferencesKey("life_seed")
        val lastStepCount = longPreferencesKey("life_last_step_count")
    }

    /** Decoded sealed values by stored string: an unchanged value never reaches the Keystore twice. */
    private val memo = com.riyo.app.data.local.SealedMemo()

    private companion object {
        val SEALED_KEYS get() = listOf(Keys.eUserName, Keys.ePilotName, Keys.eLifeLat, Keys.eLifeLon, Keys.eDeclined, Keys.eForgotten,
            Keys.eMemory, Keys.eBillLinks, Keys.eAllowedContacts)
        const val MODE_HISTORY_MS = 30L * 24 * 3_600_000
        /** Decision 5: declined and forgotten keys expire after this many days untouched. */
        const val KEY_TTL_DAYS = 180L
    }

    val settings: Flow<RiyoSettings> = store.data.map { p ->
        val allowedStored = storedAllowed(p)
        RiyoSettings(
            onboardingDone = p[Keys.onboardingDone] ?: false,
            userName = memo.open(p[Keys.eUserName]) ?: "",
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
            tileKnown = com.riyo.app.domain.shortcuts.TileKnown.fromName(p[Keys.qsTileState]),
            themeMode = p[Keys.themeMode] ?: "SYSTEM",
            lastSeenAt = p[Keys.lastSeenAt] ?: 0L,
            dioLastLookedAt = p[Keys.dioLastLookedAt] ?: 0L,
            observingSince = p[Keys.observingSince] ?: 0L,
            noticedDeclined = values(sealedSet(p[Keys.eDeclined])),
            billLinks = values(sealedSet(p[Keys.eBillLinks])).filter { '=' in it }
                .associate { it.substringBeforeLast('=') to (it.substringAfterLast('=') == "1") },
            riyoOnlyApps = p[Keys.riyoOnlyApps] ?: emptySet(),
            relayOnSince = p[Keys.relayOnAt],
            relayMissedCalls = p[Keys.relayMissedCalls] ?: false,
            pullMode = p[Keys.pullMode] ?: false,
            pullExceptions = p[Keys.pullExceptions] ?: emptySet(),
            forgottenLearning = values(sealedSet(p[Keys.eForgotten])),
            captureLocked = p[Keys.captureLocked] ?: false,
            learningResetAt = p[Keys.learningResetAt] ?: 0L,
            hideNames = p[Keys.hideNames] ?: isFreshInstall(p),
            contactsOnly = com.riyo.app.domain.engine.ContactsOnlyConfig(p[Keys.contactsOnly] ?: false, p[Keys.contactsOnlyUntil] ?: 0L, p[Keys.contactsOnlyStarred] ?: false),
            allowedContacts = allowedStored.people, contactsOnlyGuideSeen = allowedStored.guideSeen, contactsOnlyLastChoice = allowedStored.last,
            digestEnabled = p[Keys.digestEnabled] ?: false,
            digestHours = p[Keys.digestHours]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
            flowGuard = p[Keys.flowGuard] ?: false,
            flowHeldDay = p[Keys.flowHeldDay] ?: "",
            flowHeldCount = p[Keys.flowHeldCount] ?: 0,
            lifeLat = memo.open(p[Keys.eLifeLat])?.toDoubleOrNull(),
            lifeLon = memo.open(p[Keys.eLifeLon])?.toDoubleOrNull(),
            birthYear = p[Keys.birthYear],
            stepsEnabled = p[Keys.stepsEnabled] ?: false,
            momentAlerts = p[Keys.momentAlerts] ?: false,          // Decision 1: opt-in, default off
            ritualsComingUp = p[Keys.ritualsComingUp] ?: true,
            relationshipSuggestions = p[Keys.relationshipSuggestions] ?: false,   // A6: default OFF
            birthdayReminders = p[Keys.birthdayReminders] ?: true,
            lioEnabled = p[Keys.lioEnabled] ?: false,
            lioPayments = p[Keys.lioPayments] ?: true,
            lioIdle = p[Keys.lioIdle] ?: true,
            lioCalendar = p[Keys.lioCalendar] ?: false,
            pilotId = p[Keys.pilotId] ?: "",
            pilotName = memo.open(p[Keys.ePilotName]) ?: "",
            lifeSeed = p[Keys.lifeSeed] ?: 0L,
            lastStepCount = p[Keys.lastStepCount] ?: -1L,
            behaviour = BehaviourSettings(
                enabled = p[Keys.behaviourEnabled] ?: false,
                perAppDetail = p[Keys.behaviourPerApp] ?: true,
                keepHistory = p[Keys.behaviourHistory] ?: true,
                notificationAnalysis = p[Keys.behaviourNotifications] ?: false,
                cursor = p[Keys.usageCursor],
                firstMeasuredAt = p[Keys.usageFirst],
                lastCollectedAt = p[Keys.usageLast],
                measurementVersion = p[Keys.usageVersion] ?: 0,
                appCategories = pairs(p[Keys.appCategories]),
                patternsHidden = pairs(p[Keys.patternsHidden]).mapNotNull { (k, v) -> v.toLongOrNull()?.let { k to it } }.toMap(),
                allowSuggestions = p[Keys.allowSuggestions] ?: true,
                allowHold = p[Keys.allowHold] ?: false,
                experimentDays = p[Keys.experimentDays] ?: 7,
                quietWindow = window(p[Keys.quietWindow]),
                focusWindow = window(p[Keys.focusWindow]),
                homeInsights = p[Keys.homeInsights] ?: false,
                memory = memory(sealedSet(p[Keys.eMemory])),
            ),
        )
    }

    override suspend fun current(): RiyoSettings = settings.first()

    /**
     * Owner decision OWNER-DIOV2-FOLLOWUPS-1029: "Hide names on Home" is ON by default for NEW installs only. A fresh
     * install (or one just erased) has neither the onboarding marker nor a stored Hide names choice; every install that
     * has ever reached onboarding has `onboarding_done` stored (true after setup, false after a replay), so an upgrade
     * from 0.57.x/0.58.0 never reads as fresh. A stored Hide names value always wins.
     */
    private fun isFreshInstall(p: Preferences): Boolean = p[Keys.onboardingDone] == null

    /** Completing setup on a fresh install stores the new-install default once; it never overwrites a stored choice or touches a replay. */
    suspend fun setOnboardingDone(done: Boolean) = write {
        if (done && it[Keys.hideNames] == null && it[Keys.onboardingDone] == null) it[Keys.hideNames] = true
        it[Keys.onboardingDone] = done
    }
    suspend fun setUserName(name: String) = write { seal(it, Keys.eUserName, name.trim().take(40)) }
    suspend fun setProcessingEnabled(enabled: Boolean) = write { it[Keys.processingEnabled] = enabled }
    suspend fun setRetentionDays(days: Int) = write { it[Keys.retentionDays] = days.coerceIn(1, 30) }
    suspend fun setAutoClearNoise(enabled: Boolean) = write { it[Keys.autoClearNoise] = enabled }

    /** Switch mode. Returns true if it actually changed. Nothing else is touched. */
    suspend fun setMode(mode: AttentionMode, at: Long = System.currentTimeMillis()): Boolean {
        if (current().mode.mode == mode) return false
        write {
            // Mode history (Phase 3B): the period that just ended, kept 30 days. Mode names and times only.
            val prev = AttentionMode.fromName(it[Keys.mode])
            if (it[Keys.modeHistorySince] == null) it[Keys.modeHistorySince] = at
            val start = (it[Keys.modeSince] ?: 0L).takeIf { s -> s > 0 } ?: it[Keys.modeHistorySince] ?: at
            val kept = it[Keys.modeHistory].orEmpty().filter { e -> (e.split('|').getOrNull(2)?.toLongOrNull() ?: 0L) >= at - MODE_HISTORY_MS }
            it[Keys.modeHistory] = (kept + "${prev.name}|$start|$at").toSet()
            it[Keys.mode] = mode.name
            it[Keys.modeSince] = at
        }
        return true
    }

    /** Starts recording mode history (once; from then on, focus periods can be measured). */
    suspend fun startModeHistory(now: Long = System.currentTimeMillis()) {
        write { if (it[Keys.modeHistorySince] == null) it[Keys.modeHistorySince] = now }
    }

    override suspend fun modeHistory(now: Long): ModeHistory? {
        val p = store.data.first()
        val since = p[Keys.modeHistorySince] ?: return null
        val closed = p[Keys.modeHistory].orEmpty().mapNotNull { e ->
            val parts = e.split('|')
            val a = parts.getOrNull(1)?.toLongOrNull()
            val b = parts.getOrNull(2)?.toLongOrNull()
            if (parts.size == 3 && a != null && b != null && b > a) ModePeriod(parts[0], a, b) else null
        }
        val currentSince = (p[Keys.modeSince] ?: 0L).takeIf { it > 0 } ?: since
        val periods = (closed + ModePeriod(AttentionMode.fromName(p[Keys.mode]).name, currentSince, now)).sortedBy { it.start }
        return ModeHistory(minOf(since, periods.minOf { it.start }), periods)
    }

    suspend fun setThemeMode(mode: String) = write { it[Keys.themeMode] = mode }

    suspend fun setUseContacts(enabled: Boolean) = write { it[Keys.useContacts] = enabled }
    suspend fun setProfilePromptDone() = write { it[Keys.profilePromptDone] = true }
    suspend fun setTileKnown(known: com.riyo.app.domain.shortcuts.TileKnown) = write { it[Keys.qsTileState] = known.name }

    /**
     * Notification completeness (F2): one failed attempt to save a notification today. Kept here, outside the encrypted
     * database, because a save usually fails when that database does. Only a date and a number: no content, no app,
     * no key. It counts attempts, not notifications (the shade catch-up can try the same one again). A new day starts at 0.
     */
    suspend fun recordIngestFailure(today: java.time.LocalDate = java.time.LocalDate.now()) = write { p ->
        val day = today.toString()
        val before = if (p[Keys.ingestFailedDay] == day) p[Keys.ingestFailedCount] ?: 0 else 0
        p[Keys.ingestFailedDay] = day
        p[Keys.ingestFailedCount] = before + 1
    }

    /** Failed save attempts on [today] (0 on another day or when nothing failed). */
    fun observeFailedSaveAttempts(today: () -> java.time.LocalDate = { java.time.LocalDate.now() }): Flow<Int> =
        store.data.map { p -> if (p[Keys.ingestFailedDay] == today().toString()) p[Keys.ingestFailedCount] ?: 0 else 0 }
    suspend fun setDigest(enabled: Boolean, hours: List<Int>) = write { it[Keys.digestEnabled] = enabled; it[Keys.digestHours] = hours.joinToString(",") }
    suspend fun setFlowGuard(on: Boolean) = write { it[Keys.flowGuard] = on }
    /** Rounded to 0.1° (about 10 km): enough for sunrise, never a trail. Null clears it. */
    suspend fun setLifePlace(lat: Double?, lon: Double?) = write {
        // One coarse value, replaced, never accumulated (Decision 5).
        if (lat == null || lon == null) { it.remove(Keys.eLifeLat); it.remove(Keys.eLifeLon) }
        else { seal(it, Keys.eLifeLat, (Math.round(lat * 10) / 10.0).toString()); seal(it, Keys.eLifeLon, (Math.round(lon * 10) / 10.0).toString()) }
    }
    suspend fun setBirthYear(y: Int?) = write { if (y == null) it.remove(Keys.birthYear) else it[Keys.birthYear] = y }
    suspend fun setLio(enabled: Boolean? = null, payments: Boolean? = null, idle: Boolean? = null, calendar: Boolean? = null) = write {
        enabled?.let { v -> it[Keys.lioEnabled] = v }; payments?.let { v -> it[Keys.lioPayments] = v }
        idle?.let { v -> it[Keys.lioIdle] = v }; calendar?.let { v -> it[Keys.lioCalendar] = v }
    }
    suspend fun setPilotName(name: String) = write { seal(it, Keys.ePilotName, name.trim().take(30)) }
    /** Created once; random, so it identifies the install, not the person or the phone. */
    suspend fun pilotId(): String {
        current().pilotId.takeIf { it.isNotEmpty() }?.let { return it }
        val id = java.util.UUID.randomUUID().toString()
        write { it[Keys.pilotId] = id }
        return id
    }
    suspend fun setMomentAlerts(on: Boolean) = write { it[Keys.momentAlerts] = on }
    suspend fun setRitualsComingUp(on: Boolean) = write { it[Keys.ritualsComingUp] = on }
    /** P3-G1: turning it off or on never erases anyone's boundary or your "Not now" / "Not from this" choices. */
    suspend fun setRelationshipSuggestions(on: Boolean) = write { it[Keys.relationshipSuggestions] = on }
    suspend fun setBirthdayReminders(on: Boolean) = write { it[Keys.birthdayReminders] = on }
    suspend fun setStepsEnabled(on: Boolean) = write { it[Keys.stepsEnabled] = on; if (!on) it[Keys.lastStepCount] = -1L }
    suspend fun setLastStepCount(v: Long) = write { it[Keys.lastStepCount] = v }
    /** The tree's shape seed: created once, so the same person always sees the same tree. */
    suspend fun lifeSeed(): Long {
        current().lifeSeed.takeIf { it != 0L }?.let { return it }
        val seed = java.security.SecureRandom().nextLong().let { if (it == 0L) 1L else it }
        write { it[Keys.lifeSeed] = seed }
        return seed
    }
    suspend fun countFlowHeld(day: String) = write {
        val same = it[Keys.flowHeldDay] == day
        it[Keys.flowHeldDay] = day
        it[Keys.flowHeldCount] = (if (same) it[Keys.flowHeldCount] ?: 0 else 0) + 1
    }
    suspend fun setLastSeen(at: Long) = write { it[Keys.lastSeenAt] = at }
    /** DIO PROTOTYPE (freeze): the user left the Dio landing at [at]. */
    suspend fun setDioLastLooked(at: Long) = write { it[Keys.dioLastLookedAt] = at }

    /** D-8: records [at] as the start of Riyo's observable timeline ONLY if none is recorded yet. A stored value is never overwritten. */
    suspend fun recordObservingSince(at: Long) = write { if ((it[Keys.observingSince] ?: 0L) <= 0L && at > 0L) it[Keys.observingSince] = at }
    suspend fun setRelayMissedCalls(on: Boolean) = write { it[Keys.relayMissedCalls] = on }
    suspend fun setPullMode(on: Boolean) = write { it[Keys.pullMode] = on }
    /** Pull mode: [excluded] = this app is left alone. */
    suspend fun setPullException(pkg: String, excluded: Boolean) = write { it[Keys.pullExceptions] = (it[Keys.pullExceptions] ?: emptySet()).let { s -> if (excluded) s + pkg else s - pkg } }
    /** Stored only as a salted hash, touched today (Decision 5: expires after 180 days untouched). */
    suspend fun forgetLearning(key: String) = write { touch(it, Keys.eForgotten, if (IdHash.isHashed(key)) key else IdHash.of(key)) }
    suspend fun setRiyoOnly(pkg: String, on: Boolean) = write { it[Keys.riyoOnlyApps] = (it[Keys.riyoOnlyApps] ?: emptySet()).let { s -> if (on) s + pkg else s - pkg } }
    /** A14 §2.9: the user acknowledged the one-time relay notice. The first acknowledgement is the switch-on moment; later ones change nothing. */
    suspend fun acknowledgeRelayNotice(now: Long = System.currentTimeMillis()) = write { if (it[Keys.relayOnAt] == null) it[Keys.relayOnAt] = now }
    /** Sender-derived keys arrive already hashed (Noticing); every entry is touched today and expires after 180 days untouched. */
    suspend fun declineNoticed(key: String) = write { touch(it, Keys.eDeclined, key) }

    /**
     * Remember the user's "Same bill?" answer for this pair of alert signatures. The pair key holds card digits, so only
     * its hash is stored (sealed), and a later answer for the same pair replaces the earlier one.
     */
    suspend fun linkBills(pairKey: String, same: Boolean) = write { p ->
        val h = if (IdHash.isHashed(pairKey)) pairKey else IdHash.of(pairKey)
        sealSet(p, Keys.eBillLinks, sealedSet(p[Keys.eBillLinks]).filterNot { it.substringBeforeLast('@').substringBeforeLast('=') == h }.toSet())
        touch(p, Keys.eBillLinks, "$h=${if (same) 1 else 0}")
    }
    /** Forget remembered "not now" answers that start with [prefix] (e.g. Lio's muted places). */
    suspend fun clearNoticed(prefix: String) = write { sealSet(it, Keys.eDeclined, sealedSet(it[Keys.eDeclined]).filterNot { e -> e.startsWith(prefix) }.toSet()) }

    suspend fun setBehaviourEnabled(v: Boolean) = write { it[Keys.behaviourEnabled] = v }
    suspend fun setBehaviourPerApp(v: Boolean) = write { it[Keys.behaviourPerApp] = v }
    suspend fun setBehaviourHistory(v: Boolean) = write { it[Keys.behaviourHistory] = v }
    suspend fun setBehaviourNotifications(v: Boolean) = write { it[Keys.behaviourNotifications] = v }

    // ------------------------------------------------------------ Phase 3C preferences

    suspend fun setAllowSuggestions(v: Boolean) = write { it[Keys.allowSuggestions] = v }
    suspend fun setAllowHold(v: Boolean) = write { it[Keys.allowHold] = v }
    suspend fun setExperimentDays(v: Int) = write { it[Keys.experimentDays] = v.coerceIn(3, 28) }
    suspend fun setQuietWindow(w: Pair<Int, Int>?) = write { if (w == null) it.remove(Keys.quietWindow) else it[Keys.quietWindow] = "${w.first}-${w.second}" }
    suspend fun setFocusWindow(w: Pair<Int, Int>?) = write { if (w == null) it.remove(Keys.focusWindow) else it[Keys.focusWindow] = "${w.first}-${w.second}" }
    suspend fun setHomeInsights(v: Boolean) = write { it[Keys.homeInsights] = v }

    /** Changes what Riyo learned from your answers (and only from your answers). */
    suspend fun updateMemory(change: (com.riyo.app.domain.behaviour.SuggestionMemory) -> com.riyo.app.domain.behaviour.SuggestionMemory) =
        write { sealSet(it, Keys.eMemory, encodeMemory(change(memory(sealedSet(it[Keys.eMemory]))))) }

    suspend fun resetMemory() = write { it.remove(Keys.eMemory) }

    // ------------------------------------------------------------------ Contract v4: sealed values, hashed keys

    private fun seal(p: androidx.datastore.preferences.core.MutablePreferences, key: Preferences.Key<String>, value: String) {
        // Never written in plaintext: if it can't be sealed, it isn't stored.
        SecretBox.seal(value)?.let { p[key] = it } ?: p.remove(key)
    }
    private fun sealedSet(stored: String?): Set<String> = memo.open(stored)?.split('\n')?.filter { it.isNotEmpty() }?.toSet().orEmpty()
    private fun sealSet(p: androidx.datastore.preferences.core.MutablePreferences, key: Preferences.Key<String>, set: Set<String>) {
        if (set.isEmpty()) p.remove(key) else seal(p, key, set.joinToString("\n"))
    }
    private fun today(): Long = java.time.LocalDate.now().toEpochDay()
    /** "value@epochDay": live entries only (untouched for more than [KEY_TTL_DAYS] days expire). */
    private fun values(entries: Set<String>): Set<String> = entries.filter { live(it) }.map { it.substringBeforeLast('@') }.toSet()
    private fun live(entry: String): Boolean = entry.substringAfterLast('@', "").toLongOrNull()?.let { today() - it <= KEY_TTL_DAYS } ?: true
    private fun touch(p: androidx.datastore.preferences.core.MutablePreferences, key: Preferences.Key<String>, value: String) {
        val rest = sealedSet(p[key]).filter { live(it) && it.substringBeforeLast('@') != value }
        sealSet(p, key, (rest + "$value@${today()}").toSet())
    }

    /** Retention (Decision 5): drop declined / forgotten keys untouched for 180 days. */
    suspend fun pruneLearningKeys() = write { p ->
        sealSet(p, Keys.eDeclined, sealedSet(p[Keys.eDeclined]).filter { live(it) }.toSet())
        sealSet(p, Keys.eForgotten, sealedSet(p[Keys.eForgotten]).filter { live(it) }.toSet())
        sealSet(p, Keys.eBillLinks, sealedSet(p[Keys.eBillLinks]).filter { live(it) }.toSet())
    }

    /** Reset learning (Decision 6, D only): declined and forgotten keys go, and older evidence stops teaching. */
    suspend fun resetLearningKeys(now: Long = System.currentTimeMillis()) = write { p ->
        p.remove(Keys.eDeclined); p.remove(Keys.eForgotten); p.remove(Keys.eMemory); p.remove(Keys.eBillLinks); p[Keys.learningResetAt] = now
    }

    // ------------------------------------------------------------------ A19 Contacts only

    private fun storedAllowed(p: Preferences): com.riyo.app.domain.engine.ContactsOnlyStored =
        com.riyo.app.domain.engine.AllowedListCodec.decode(memo.open(p[Keys.eAllowedContacts]))

    /** Writes the sealed value; empty and default = removed. Never plaintext: if it can't be sealed it isn't stored. */
    private fun putAllowed(p: androidx.datastore.preferences.core.MutablePreferences, v: com.riyo.app.domain.engine.ContactsOnlyStored) {
        val enc = com.riyo.app.domain.engine.AllowedListCodec.encode(v)
        if (enc.isEmpty()) p.remove(Keys.eAllowedContacts) else seal(p, Keys.eAllowedContacts, enc)
    }

    /** Switch the mode on/off. [untilAt] is wall-clock ms (0 = until turned off). [choice] records the last-used timer choice. */
    suspend fun setContactsOnly(on: Boolean, untilAt: Long = 0L, choice: com.riyo.app.domain.engine.TimerChoice? = null) = write { p ->
        p[Keys.contactsOnly] = on; p[Keys.contactsOnlyUntil] = if (on) untilAt else 0L
        if (choice != null) putAllowed(p, storedAllowed(p).copy(last = choice))
    }
    suspend fun setContactsOnlyStarred(on: Boolean) = write { it[Keys.contactsOnlyStarred] = on }
    suspend fun markContactsOnlyGuideSeen() = write { p -> putAllowed(p, storedAllowed(p).copy(guideSeen = true)) }

    /** Adds a person (or refreshes the name of one already on the list: duplicates by key merge). At most 50. */
    suspend fun addAllowedContact(key: String, name: String): AllowedAdd {
        var result = AllowedAdd.ADDED
        write { p ->
            val cur = storedAllowed(p)
            result = when { cur.people.any { it.key == key } -> AllowedAdd.MERGED; !cur.canAdd(key) -> AllowedAdd.LIMIT_REACHED; else -> AllowedAdd.ADDED }
            if (result != AllowedAdd.LIMIT_REACHED) putAllowed(p, cur.with(com.riyo.app.domain.engine.AllowedPerson(key, name)))
        }
        return result
    }
    suspend fun removeAllowedContact(key: String) = write { p -> storedAllowed(p).let { putAllowed(p, it.copy(people = it.people.filterNot { x -> x.key == key })) } }
    /** Permission revoked (A19-12(c)): the keys STAY, the name snapshots are cleared, and matching fails closed until re-resolved. */
    suspend fun clearAllowedNames() = write { p -> storedAllowed(p).let { putAllowed(p, it.copy(people = it.people.map { x -> x.copy(name = "") })) } }
    /** Refreshes the display-name snapshots from what the phone's Contacts say now (key -> name). Unknown keys are left alone. */
    suspend fun updateAllowedNames(names: Map<String, String>) {
        // Nothing to write when no stored name would change (the 15-minute refresh calls this every time).
        val cur = current().allowedContacts
        if (cur.none { x -> names[x.key]?.let { it != x.name } == true }) return
        writeAllowedNames(names)
    }
    private suspend fun writeAllowedNames(names: Map<String, String>) = write { p ->
        storedAllowed(p).let { putAllowed(p, it.copy(people = it.people.map { x -> names[x.key]?.let { n -> x.copy(name = n) } ?: x })) }
    }

    suspend fun setCaptureLocked(locked: Boolean) = write { it[Keys.captureLocked] = locked }
    suspend fun setHideNames(on: Boolean) = write { it[Keys.hideNames] = on }

    /** Erase everything (Decision 6): every key goes; only the capture lock is written back. */
    suspend fun eraseAll() = write { it.clear(); it[Keys.captureLocked] = true }
    suspend fun keyCount(): Int = store.data.first().asMap().size

    /**
     * One-time move from plaintext keys (before Contract v4): name, pilot name, coarse location and the suggestion memory
     * are sealed; declined and forgotten keys are hashed when they come from a sender, sealed, and dated today.
     */
    /** Tests only: set (or clear, null) the switch-on moment directly. */
    internal suspend fun setRelayOnSinceForTests(at: Long?) = write { if (at == null) it.remove(Keys.relayOnAt) else it[Keys.relayOnAt] = at }
    suspend fun migrateToV4() = write { p ->
        p.remove(Keys.relayAllRetired)                     // Decision 1: relay is per app, never "every app"
        p[Keys.userName]?.let { seal(p, Keys.eUserName, it); p.remove(Keys.userName) }
        p[Keys.pilotName]?.let { seal(p, Keys.ePilotName, it); p.remove(Keys.pilotName) }
        p[Keys.lifeLat]?.let { seal(p, Keys.eLifeLat, it); p.remove(Keys.lifeLat) }
        p[Keys.lifeLon]?.let { seal(p, Keys.eLifeLon, it); p.remove(Keys.lifeLon) }
        p[Keys.suggestionMemory]?.let { sealSet(p, Keys.eMemory, it); p.remove(Keys.suggestionMemory) }
        val day = today()
        p[Keys.noticedDeclined]?.let { old ->
            val hashed = old.map { k -> if (k.startsWith("p:s:")) "p:" + IdHash.of(k.removePrefix("p:")) else k }
            sealSet(p, Keys.eDeclined, sealedSet(p[Keys.eDeclined]) + hashed.map { "$it@$day" })
            p.remove(Keys.noticedDeclined)
        }
        p[Keys.forgottenLearning]?.let { old ->
            sealSet(p, Keys.eForgotten, sealedSet(p[Keys.eForgotten]) + old.map { (if (IdHash.isHashed(it)) it else IdHash.of(it)) + "@$day" })
            p.remove(Keys.forgottenLearning)
        }
    }

    private fun window(s: String?): Pair<Int, Int>? = s?.split('-')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    private fun memory(stored: Set<String>?): com.riyo.app.domain.behaviour.SuggestionMemory {
        fun counts(tag: String) = stored.orEmpty().mapNotNull { e ->
            val p = e.split('|')
            val t = com.riyo.app.domain.behaviour.ExperimentType.entries.firstOrNull { it.name == p.getOrNull(1) }
            if (p.size == 3 && p[0] == tag && t != null) t to (p[2].toIntOrNull() ?: 0) else null
        }.toMap()
        val hidden = stored.orEmpty().mapNotNull { e ->
            val p = e.split('|')
            if (p.size == 3 && p[0] == "H") p[1] to (p[2].toLongOrNull() ?: 0L) else null
        }.toMap()
        return com.riyo.app.domain.behaviour.SuggestionMemory(counts("A"), counts("D"), counts("U"), counts("N"), hidden)
    }

    private fun encodeMemory(m: com.riyo.app.domain.behaviour.SuggestionMemory): Set<String> =
        m.accepted.map { "A|${it.key.name}|${it.value}" }.toSet() + m.declined.map { "D|${it.key.name}|${it.value}" } +
            m.useful.map { "U|${it.key.name}|${it.value}" } + m.notUseful.map { "N|${it.key.name}|${it.value}" } +
            m.hidden.filterValues { it > System.currentTimeMillis() }.map { "H|${it.key}|${it.value}" }

    /** Set (or with null, clear) what an app is for. */
    suspend fun setAppCategory(pkg: String, category: String?) = write { p ->
        val m = pairs(p[Keys.appCategories]).toMutableMap()
        if (category == null) m.remove(pkg) else m[pkg] = category
        p[Keys.appCategories] = m.map { "${it.key}=${it.value}" }.toSet()
    }

    /** "Not now" on a pattern prompt: hidden until [until]. */
    suspend fun hidePattern(key: String, until: Long) = write { p ->
        val m = pairs(p[Keys.patternsHidden]).toMutableMap()
        m[key] = until.toString()
        p[Keys.patternsHidden] = m.map { "${it.key}=${it.value}" }.toSet()
    }

    private fun pairs(stored: Set<String>?): Map<String, String> =
        stored.orEmpty().mapNotNull { s -> s.lastIndexOf('=').takeIf { it > 0 }?.let { s.substring(0, it) to s.substring(it + 1) } }.toMap()

    override suspend fun behaviour(): BehaviourSettings = current().behaviour

    override suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long) = write {
        it[Keys.usageCursor] = cursor
        if (firstMeasuredAt != null) it[Keys.usageFirst] = firstMeasuredAt else it.remove(Keys.usageFirst)
        it[Keys.usageLast] = lastCollectedAt
    }.let { }

    override suspend fun saveMeasurementVersion(v: Int) = write { it[Keys.usageVersion] = v }.let { }

    /** Clear Behaviour history also forgets how far measurement had got (it starts fresh). */
    override suspend fun resetProgress() = write {
        it.remove(Keys.usageCursor); it.remove(Keys.usageFirst); it.remove(Keys.usageLast)
    }.let { }

    /** Mode adjustments in their stored form, for the setup backup. */
    suspend fun modeSettingsRaw(): Set<String> = store.data.first()[Keys.modeSettings].orEmpty()

    /** Adds a backup's mode adjustments; adjustments already set on this phone win. */
    suspend fun importModeSettings(stored: Set<String>) = write { p ->
        val mine = ModeSettings.decode(p[Keys.modeSettings])
        val theirs = ModeSettings.decode(stored)
        val merged = theirs.overrides.entries.fold(mine) { acc, (mode, spaces) ->
            spaces.entries.fold(acc) { a, (space, t) -> if (a.isAdjusted(mode, space)) a else a.with(mode, space, t) }
        }
        p[Keys.modeSettings] = merged.encode()
    }

    /** Adjust (or with null, reset) how [mode] treats one Space. */
    suspend fun setSpaceTreatment(mode: AttentionMode, spaceId: String, treatment: SpaceTreatment?) = write { p ->
        p[Keys.modeSettings] = ModeSettings.decode(p[Keys.modeSettings]).with(mode, spaceId, treatment).encode()
    }
}
