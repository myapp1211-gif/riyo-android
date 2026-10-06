package com.riyo.app.data.local

/**
 * Cloud-readiness G1 (docs/CLOUD_READINESS_ASSESSMENT_2026-10-06.md): every place Riyo keeps data on the phone, with its
 * owner, data class, sensitivity and retention. It is documentation that `DataInventoryTest` keeps complete; no code
 * reads it at run time, and it grants nothing.
 *
 * "What data is allowed to leave the device?" Today: **none** ([mayLeaveDevice] is false for every entry). Riyo has no
 * network (no INTERNET permission); the only ways anything leaves are files the user shares themselves through Android's
 * share sheet (the pilot report, the birthday card).
 */
object DataInventory {
    enum class Owner { DIO, FIO, LIO, MIO, TIO, CORE }

    enum class DataClass {
        /** A: Riyo never sends it anywhere. Final unless a contract amendment says otherwise. */
        A_DEVICE_LOCAL,
        /**
         * B-candidate: could become user-controlled cloud data under a future, separately approved contract and the user's
         * explicit consent (OD-6). A candidate only: not a permission, and nothing here is sent today.
         */
        B_CANDIDATE,
        /** C: aggregate, de-identified product analytics. Reserved: no analytics contract exists (OD-8), so nothing is C. */
        C_ANALYTICS,
    }

    enum class Sensitivity(val personal: Boolean) {
        /** Other people's words and senders as they arrived (notification content). */
        THIRD_PARTY_CONTENT(true),
        /** What the user wrote, chose or confirmed. */
        USER_AUTHORED(true),
        /** Measured or derived from this person's phone or behaviour (usage, counts, learned patterns, hashed keys, times). */
        PERSONAL_DERIVED(true),
        /** Keys and salts. */
        SECRET(true),
        /** Operational state with no content and nothing about the person (work queues, flags). */
        CONTENT_FREE(false),
    }

    enum class RetentionRule {
        /** Kept until the user deletes it (and by Erase Everything). */
        UNTIL_USER_DELETES,
        /** The user's notification retention: 1 / 3 / 7 / 30 days (default 7). */
        NOTIFICATION_SETTING,
        /** A fixed period, in [Retention.days]. */
        FIXED_DAYS,
        /** Never outlives the source it was made from. */
        TIED_TO_SOURCE,
        /** A queue entry: deleted when processed; bounded attempts. */
        UNTIL_PROCESSED,
        /** One current value, overwritten in place. */
        REPLACED_IN_PLACE,
        /** No automatic expiry; removed by Erase Everything (or replaced). */
        UNTIL_ERASE,
    }

    data class Retention(val rule: RetentionRule, val days: Int? = null, val note: String = "")

    enum class Kind { ROOM_TABLE, DATASTORE_GROUP, SHARED_PREFERENCES, FILE }

    /**
     * One store. [name] is the table, the DataStore group, the preferences file or the path under app storage.
     * [keys]: the DataStore keys in this group. [code]: where it is written, as "File.kt:token" (checked by the test).
     */
    data class Entry(
        val kind: Kind,
        val name: String,
        val owner: Owner,
        val dataClass: DataClass,
        val sensitivity: Sensitivity,
        val retention: Retention,
        val userAuthored: Boolean,
        val note: String = "",
        val keys: Set<String> = emptySet(),
        val code: List<String> = emptyList(),
    )

    /** No contract permits any data to leave the device (OD-6, OD-11). A future contract changes this, not a flag. */
    @Suppress("UNUSED_PARAMETER")
    fun mayLeaveDevice(entry: Entry): Boolean = false

    private fun table(name: String, owner: Owner, cls: DataClass, s: Sensitivity, r: Retention, authored: Boolean, note: String = "") =
        Entry(Kind.ROOM_TABLE, name, owner, cls, s, r, authored, note)

    private val A = DataClass.A_DEVICE_LOCAL
    private val B = DataClass.B_CANDIDATE
    private fun days(n: Int, note: String = "") = Retention(RetentionRule.FIXED_DAYS, n, note)
    private val userDeletes = Retention(RetentionRule.UNTIL_USER_DELETES)
    private val tied = Retention(RetentionRule.TIED_TO_SOURCE)
    private val untilErase = Retention(RetentionRule.UNTIL_ERASE)

    val tables: List<Entry> = listOf(
        // ---------------------------------------------------------------- Dio
        table("notifications", Owner.DIO, A, Sensitivity.THIRD_PARTY_CONTENT, Retention(RetentionRule.NOTIFICATION_SETTING), false,
            "Notification history never leaves the device (manifest backup rule; master contract line 588)"),
        table("reminders", Owner.DIO, A, Sensitivity.USER_AUTHORED, tied, true, "Reminders on notifications; orphans removed with their notification"),
        table("rule_log", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, days(90), false),
        table("spaces", Owner.DIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Your Spaces"),
        table("rules", Owner.DIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Your rules; a rule can name a sender (personal)"),
        table("daily_stats", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, days(90), false),
        table("corrections", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, days(180, "untouched"), false),
        table("behavior", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, days(180, "untouched"), false),
        table("event_ledger", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, days(90), false),
        table("source_days", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, days(90, "per app; per person no longer than notification content"), false),
        // ---------------------------------------------------------------- Fio
        table("usage_sessions", Owner.FIO, A, Sensitivity.PERSONAL_DERIVED, days(14), false),
        table("usage_days", Owner.FIO, A, Sensitivity.PERSONAL_DERIVED, days(180, "2 without history"), false),
        table("usage_app_days", Owner.FIO, A, Sensitivity.PERSONAL_DERIVED, days(180, "2 without history"), false),
        table("behaviour_days", Owner.FIO, A, Sensitivity.PERSONAL_DERIVED, days(180, "2 without history"), false),
        table("behaviour_goals", Owner.FIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Goals you chose"),
        table("behaviour_experiments", Owner.FIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Experiments you chose"),
        // ---------------------------------------------------------------- Lio (People: Lio per contract v1.8 #30; ownership is OD-1)
        table("lio_memories", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Moments (canonical, user-confirmed)"),
        table("user_labels", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("moment_labels", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("lio_candidates", Owner.LIO, A, Sensitivity.PERSONAL_DERIVED,
            Retention(RetentionRule.TIED_TO_SOURCE, note = "open: no longer than notification content; closed: 90 days"), false,
            "Possible moments from notifications and calendar; never confirmed"),
        table("people", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "OD-1 (RIO ownership) unresolved. contactKey / senderLabel are this phone's contact and notification links: never portable"),
        table("life_moments", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Birthdays and dates that matter; OD-1"),
        // ---------------------------------------------------------------- Tio (derived: re-derived per device, never synced as fact)
        table("life_days", Owner.TIO, A, Sensitivity.PERSONAL_DERIVED, days(365, "2 without history"), false),
        table("life_snapshots", Owner.TIO, A, Sensitivity.PERSONAL_DERIVED, days(365, "2 without history"), false),
        table("life_recognitions", Owner.TIO, A, Sensitivity.PERSONAL_DERIVED, days(365, "untouched"), false),
        table("step_hours", Owner.TIO, A, Sensitivity.PERSONAL_DERIVED, days(90), false, "Steps per hour from Health Connect (with permission)"),
        table("mirror_weeks", Owner.TIO, A, Sensitivity.PERSONAL_DERIVED, untilErase, false, "Life Mirror (2C-1)"),
        table("mirror_statements", Owner.TIO, A, Sensitivity.PERSONAL_DERIVED, untilErase, false, "Regenerated statements; removed when no longer true"),
        table("mirror_not_true", Owner.TIO, B, Sensitivity.USER_AUTHORED, untilErase, true, "Your \"Not true\" answers"),
        table("mirror_template_off", Owner.TIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Statements you switched off"),
        table("mirror_notes", Owner.TIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Your weekly note"),
        table("evidence_links", Owner.TIO, A, Sensitivity.PERSONAL_DERIVED, tied, false, "DERIVED_FROM links (G-04)"),
        // ---------------------------------------------------------------- Riyo Core
        table("evidence_items", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, tied, false,
            "Shared Life Event Layer, published by Dio/Fio/Lio; content-free; ids per install (G-01/G-03); device-derived (OD-3)"),
        table("coverage_intervals", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, tied, false),
        table("coverage_transitions", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, tied, false),
        table("evidence_outbox", Owner.CORE, A, Sensitivity.CONTENT_FREE, Retention(RetentionRule.UNTIL_PROCESSED), false, "Local work queue, never a network outbox"),
        table("consent_registry", Owner.CORE, A, Sensitivity.USER_AUTHORED, untilErase, true, "This device's consent; reset to defaults by Erase"),
        table("liveness", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, Retention(RetentionRule.REPLACED_IN_PLACE), false),
        table("blind_periods", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, days(30), false),
        table("user_profile", Owner.CORE, A, Sensitivity.USER_AUTHORED, Retention(RetentionRule.REPLACED_IN_PLACE), true,
            "Name, date of birth, email: \"never sent anywhere\" (master contract #33) until an account contract (OD-7)"),
    )

    /** The one DataStore file, `riyo_settings`, by group. Every key in `SettingsRepository` belongs to exactly one group. */
    val settings: List<Entry> = listOf(
        Entry(Kind.DATASTORE_GROUP, "riyo_settings: sealed personal values", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, untilErase, true,
            "Sealed by SecretBox: your name, your pilot name, your life place (location), hashed declined/forgotten keys, suggestion memory, bill links",
            keys = setOf("e_user_name", "e_pilot_name", "e_life_lat", "e_life_lon", "e_noticed_declined", "e_forgotten_learning", "e_suggestion_memory", "e_bill_links")),
        Entry(Kind.DATASTORE_GROUP, "riyo_settings: legacy plaintext keys", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, untilErase, true,
            "Read only to migrate into the sealed keys above, then removed",
            keys = setOf("user_name", "pilot_name", "life_lat", "life_lon", "noticed_declined", "forgotten_learning")),
        Entry(Kind.DATASTORE_GROUP, "riyo_settings: installation identifiers", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, untilErase, false,
            "Per install, regenerated after Erase. Never an account or device identity (assessment §K)",
            keys = setOf("pilot_id", "life_seed")),
        Entry(Kind.DATASTORE_GROUP, "riyo_settings: your preferences", Owner.CORE, B, Sensitivity.USER_AUTHORED, untilErase, true,
            "Choices you made (some name apps or include your birth year)",
            keys = setOf("hide_names_home", "processing_enabled", "retention_days", "auto_clear_noise", "attention_mode", "attention_mode_spaces",
                "use_contacts", "behaviour_enabled", "behaviour_per_app", "behaviour_history", "behaviour_notifications", "behaviour_app_categories",
                "behaviour_patterns_hidden", "behaviour_allow_suggestions", "theme_mode", "behaviour_allow_hold", "behaviour_experiment_days",
                "behaviour_quiet_window", "behaviour_focus_window", "behaviour_home_insights", "riyo_only_apps", "relay_all", "relay_missed_calls",
                "pull_mode", "pull_exceptions", "digest_enabled", "digest_hours", "flow_guard", "life_birth_year", "life_steps_enabled",
                "moment_alerts", "birthday_reminders", "lio_enabled", "lio_payments", "lio_idle", "lio_calendar")),
        Entry(Kind.DATASTORE_GROUP, "riyo_settings: operational state", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, untilErase, false,
            "Cursors, versions, flags and counters about this phone",
            keys = setOf("capture_locked", "learning_reset_at", "onboarding_done", "profile_prompt_done", "attention_mode_since", "usage_cursor",
                "usage_first_measured", "usage_last_collected", "usage_measurement_version", "mode_history", "mode_history_since",
                "behaviour_suggestion_memory", "home_last_seen_at", "flow_held_day", "flow_held_count", "life_last_step_count")),
    ).map { it.copy(code = listOf("SettingsRepository.kt:\"riyo_settings\"")) }

    val preferencesAndFiles: List<Entry> = listOf(
        Entry(Kind.FILE, "databases/riyo.db (+ -wal, -shm, -journal, .convert, .previous, .source)", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, untilErase, false,
            "The SQLCipher database holding every table above; each table keeps its own class",
            code = listOf("RiyoDatabase.kt:NAME", "DatabaseStorage.kt:getDatabasePath(name)")),
        Entry(Kind.FILE, "files/riyo_db.key", Owner.CORE, A, Sensitivity.SECRET, untilErase, false, "Database key, sealed by the Android Keystore",
            code = listOf("DatabaseStorage.kt:keyFileName", "EraseEverything.kt:KEY_FILE")),
        Entry(Kind.FILE, "files/riyo_id_salt", Owner.CORE, A, Sensitivity.SECRET, untilErase, false, "IdHash salt (G-01), sealed by the Keystore",
            code = listOf("Secrets.kt:SALT_FILE", "EraseEverything.kt:SALT_FILE")),
        Entry(Kind.SHARED_PREFERENCES, "shared_prefs/riyo_storage", Owner.CORE, A, Sensitivity.CONTENT_FREE, untilErase, false,
            "Storage health flags (data lost at, conversion stuck since, salt reset at)",
            code = listOf("DatabaseStorage.kt:PREFS", "Secrets.kt:DatabaseStorage.PREFS", "EraseEverything.kt:DatabaseStorage.PREFS")),
        Entry(Kind.SHARED_PREFERENCES, "shared_prefs/riyo_erase", Owner.CORE, A, Sensitivity.CONTENT_FREE,
            Retention(RetentionRule.REPLACED_IN_PLACE, note = "until acknowledged"), false, "The last Erase result: ok, what remains, when",
            code = listOf("EraseEverything.kt:(PREFS")),
        Entry(Kind.FILE, "files/pilot/health.log", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, days(30, "rolling, at most 400 lines"), false,
            "Pilot health log; leaves only inside a pilot report the tester shares",
            code = listOf("PilotLog.kt:\"pilot/health.log\"", "EraseEverything.kt:filesDir, \"pilot\"")),
        Entry(Kind.FILE, "files/pilot/usage.tsv", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, days(30, "rolling"), false,
            "Pilot opens and minutes in Riyo, screen route patterns",
            code = listOf("PilotLog.kt:\"pilot/usage.tsv\"", "EraseEverything.kt:filesDir, \"pilot\"")),
        Entry(Kind.FILE, "cache/pilot/", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, Retention(RetentionRule.REPLACED_IN_PLACE), false,
            "The counts-only pilot report, written when the tester asks to share it (Riyo sends nothing)",
            code = listOf("PilotReporter.kt:cacheDir, \"pilot\"", "EraseEverything.kt:listOf(\"pilot\", \"cards\")")),
        Entry(Kind.FILE, "cache/cards/riyo-birthday-card.png", Owner.LIO, A, Sensitivity.USER_AUTHORED, Retention(RetentionRule.REPLACED_IN_PLACE), true,
            "Your birthday card (Gate C): name + day + month; you share it yourself (Riyo sends nothing)",
            code = listOf("BirthdayCards.kt:cacheDir, \"cards\"", "EraseEverything.kt:cacheDir, \"cards\"", "EraseEverything.kt:listOf(\"pilot\", \"cards\")")),
    )

    val all: List<Entry> get() = tables + settings + preferencesAndFiles
}
