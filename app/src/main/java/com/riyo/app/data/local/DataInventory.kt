package com.riyo.app.data.local

/**
 * Cloud-readiness G1 + M1 (docs/CLOUD_READINESS_ASSESSMENT_2026-10-06.md, docs/M1_CLOUD_READY_SEMANTICS.md): every place
 * personal data can exist because of Riyo (the Data Copy Register on Android), with its owner, sensitivity tier (T0–T4),
 * location class, retention and whether it is a future sync candidate. It is documentation that `DataInventoryTest` keeps
 * complete; no code reads it at run time, and it grants nothing.
 *
 * "What data is allowed to leave the device?" Today: **none**. Every entry is [Location.LOCAL_ONLY] and [mayLeaveDevice] is
 * false. Riyo has no network (no INTERNET permission); the only ways anything leaves are files the user shares themselves
 * through Android's share sheet (the pilot report, the birthday card) and the setup backup the user saves through the
 * system file picker (Settings, "Back up": `riyo-setup.json`, plain JSON, not encrypted; rules about apps, categories and
 * Spaces, custom Spaces and mode adjustments; no rule with a sender, no notification content), and the full backup file the
 * user saves the same way (contract v2.3 #50: everything above, encrypted with the user's password, which Riyo never stores).
 * A future contract, not a field, changes this.
 */
object DataInventory {
    /** The owner ADR of 2026-10-07: Dio, Fio, Lio, Mio, RIO, Tio, with Riyo Core above them. */
    enum class Owner { DIO, FIO, LIO, MIO, RIO, TIO, CORE }

    /** M1: the approved sensitivity tiers. A tier describes the data; it never permits anything. */
    enum class Tier {
        /** Non-personal configuration. */
        T0_CONFIGURATION,
        /** Content-free operational state. */
        T1_OPERATIONAL,
        /** Personal behavioural aggregates (counts, durations, measured days). */
        T2_BEHAVIOURAL,
        /** Personal content the user wrote or chose. */
        T3_PERSONAL_CONTENT,
        /** Highest sensitivity: relationships, health/body, location, identity, raw notification text and senders, keys. */
        T4_HIGHEST,
    }

    /** M1: where a copy may live. Everything is LOCAL_ONLY; nothing becomes USER_CLOUD or ANALYTICS because this exists. */
    enum class Location { LOCAL_ONLY, USER_CLOUD, ANALYTICS }

    /**
     * Whether a store is a candidate for future user-controlled sync (OD-6), under a separately approved contract and the
     * user's explicit, purpose-bound consent. A candidate is not a permission; it changes no location.
     */
    enum class SyncCandidacy { DEVICE_ONLY, CANDIDATE }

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
        /** Lives only while the process runs (memory). */
        PROCESS_LIFETIME,
        /** Held by Android, not Riyo; Riyo removes what it can (cancels its notifications, refreshes the widget). */
        SYSTEM_HELD,
    }

    data class Retention(val rule: RetentionRule, val days: Int? = null, val note: String = "")

    /**
     * ROOM_TABLE, DATASTORE_GROUP, SHARED_PREFERENCES, FILE: Riyo's own stores (checked against the code by the test).
     * MEMORY: in-process caches. SYSTEM_COPY: copies Android holds because Riyo showed or logged something.
     */
    enum class Kind { ROOM_TABLE, DATASTORE_GROUP, SHARED_PREFERENCES, FILE, MEMORY, SYSTEM_COPY }

    /**
     * One place. [name] is the table, the DataStore group, the preferences file, the path, or the copy. [keys]: the DataStore
     * keys in this group. [code]: where it is written, as "File.kt:token" (checked by the test). [tier] comes from [TIERS].
     */
    data class Entry(
        val kind: Kind,
        val name: String,
        val owner: Owner,
        val sync: SyncCandidacy,
        val sensitivity: Sensitivity,
        val retention: Retention,
        val userAuthored: Boolean,
        val note: String = "",
        val keys: Set<String> = emptySet(),
        val code: List<String> = emptyList(),
        val location: Location = Location.LOCAL_ONLY,
        /** Named keys of this group whose class differs from the group's [sync] (signed Lio Stage 1A R7, option (a)). */
        val keyClass: Map<String, SyncCandidacy> = emptyMap(),
    ) {
        val tier: Tier get() = TIERS[name] ?: error("No tier for $name")
        /** The class of one key of this group: its named exception, else the group's [sync]. */
        fun syncOf(key: String): SyncCandidacy = keyClass[key] ?: sync
        /** Why this tier is provisional and needs an owner review (null = settled by the approved model). */
        val review: String? get() = REVIEW[name]
    }

    /** No contract permits any data to leave the device (OD-6, OD-11). A future contract changes this, not a flag. */
    @Suppress("UNUSED_PARAMETER")
    fun mayLeaveDevice(entry: Entry): Boolean = false

    private fun table(name: String, owner: Owner, cls: SyncCandidacy, s: Sensitivity, r: Retention, authored: Boolean, note: String = "") =
        Entry(Kind.ROOM_TABLE, name, owner, cls, s, r, authored, note)

    private val A = SyncCandidacy.DEVICE_ONLY
    private val B = SyncCandidacy.CANDIDATE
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
        table("capture_class_days", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, days(90, "pruned with daily_stats"), false,
            "Capture S4: per-day counts by capture class; integers and the day only, no package, key, title or text"),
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
        // ---------------------------------------------------------------- Lio (People stay here until the RIO Domain Contract; ADR 2026-10-07)
        table("lio_memories", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "Moments (canonical, user-confirmed)"),
        table("user_labels", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("moment_labels", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("lio_candidates", Owner.LIO, A, Sensitivity.PERSONAL_DERIVED,
            Retention(RetentionRule.TIED_TO_SOURCE, note = "open: no longer than notification content; closed: 90 days"), false,
            "Possible moments from notifications and calendar; never confirmed"),
        table("life_moments", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "Remembered dates (birthdays, anniversaries): Lio's, per the RIO Domain Contract; removed with their person by Core's purge"),
        // ---------------------------------------------------------------- Core People Directory and RIO (Gate 3)
        // owner-approved wording 24 Oct (A19_STRINGS_APPROVAL_SHEET_V2): the People line below is scoped to the People directory (A19).
        table("people", Owner.CORE, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "Core People Directory: identity, hidden state, lifecycle (deleted people are sealed, then purged after 7 days). The People directory itself holds no contact ID or " +
                "notification sender (removed in DB v23); the separate user-chosen Contacts-only list is its own settings row. Gate 7A (DB v27): no relationship type, important or confidence; privacy and source are Core; the legacy note moves to RIO only by \"Use as context\""),
        // owner-approved wording 26 Nov 2026 (B labels phase 0 dialog, W-6): signed RIO Amendment B, labels part; DB v31 adds label2, label3.
        table("relationship_context", Owner.RIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "RIO: your labels (up to 3, in the order you added them), Season, context note and suggestions boundary per person (keyed by the Core Person uid); removed with the person"),
        // Gate 4
        table("moment_people", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "Lio: who a Moment involved, chosen by you (never inferred); never in evidence, Tio or the Mirror"),
        // Signed Lio Stage 1A R7 (OQ-7 asked again [A16]): class A (device only, never a sync candidate), tier T3; LOCAL_ONLY like every entry.
        table("memory_star", Owner.LIO, A, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("book_exclusion", Owner.LIO, A, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("collection", Owner.LIO, A, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("collection_member", Owner.LIO, A, Sensitivity.USER_AUTHORED, userDeletes, true),
        table("relationship_intentions", Owner.RIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "RIO: your Relationship Intentions, literal text, ACTIVE/ARCHIVED; never analysed, counted or evaluated"),
        table("intention_people", Owner.RIO, B, Sensitivity.USER_AUTHORED, userDeletes, true, "RIO: which people each Intention is about"),
        // Gate 5: RIO Rituals (code name: anchors). Brief: not a sync candidate.
        table("relationship_anchors", Owner.RIO, A, Sensitivity.USER_AUTHORED, userDeletes, true,
            "RIO: your Rituals (text, rhythm, archived); passive context, never tracked; the next occurrence is never stored"),
        table("anchor_people", Owner.RIO, A, Sensitivity.USER_AUTHORED, userDeletes, true, "RIO: which people each Ritual is about"),
        // P3-G1 (docs/phase3/RIO_RELATIONSHIP_SUGGESTIONS_CONTRACT.md §11): LOCAL_ONLY, not a sync candidate.
        table("relationship_suggestion_suppressions", Owner.RIO, A, Sensitivity.USER_AUTHORED,
            Retention(RetentionRule.UNTIL_USER_DELETES, note = "Not now: physically removed on its date (dismissal day + 7); Not from this: until you undo it or the person, Intention or relationship context goes"), true,
            "RIO: your \"Not now\" / \"Not from this\" choices per person and Intention; no count, history or outcome. Suggestions themselves are never stored"),
        // Signed RIO Amendment A (circles) and the owner's C-Q11 "Class A, phone only": device only, never a sync candidate; T4; LOCAL_ONLY.
        // DRAFT wording, not yet approved by name (circles phase 0 R4, W-C33 and W-C34; for the owner's approval by name in the batched words approval, plan R4 line A, still a draft).
        table("rio_circles", Owner.RIO, A, Sensitivity.USER_AUTHORED, userDeletes, true,
            "RIO: your circles: the name you typed and, if you moved it, its place in the RIO Circle picture (a layout choice only, never an order or a meaning); kept, empty, by Clear people and moments; removed by you or by Erase Everything"),
        table("rio_circle_members", Owner.RIO, A, Sensitivity.USER_AUTHORED, userDeletes, true,
            "RIO: who you put in each circle (by the Core Person uid); removed with the person, by Clear people and moments, when you take them out, or with the circle"),
        // ---------------------------------------------------------------- Mio (A22: the subscriptions and AutoPay the owner chose to keep)
        table("mio_recurring", Owner.MIO, A, Sensitivity.USER_AUTHORED, userDeletes, true,
            "A22: a subscription or AutoPay record the owner kept: shop name, usual amount, interval, statuses, the owner's answers, days. At most 50. Removed by the owner or Erase Everything; kept by Delete history. No message text, sender, app or account digits."),
        table("mio_recurring_payments", Owner.MIO, A, Sensitivity.USER_AUTHORED, userDeletes, true,
            "A22: day and exact amount of up to the last 6 payments per kept record (observed or added by the owner), and a one-way key of the source alert that is nulled when that alert is gone. Not limited in time (a yearly record can reach back about six years); removed with its record."),
        table("mio_recurring_dismissed", Owner.MIO, A, Sensitivity.PERSONAL_DERIVED, days(180, "since the key was last matched; at most 200, the oldest rolls off"), false,
            "A22: a salted one-way key of a shop the owner said is not a subscription (or removed after cancelling), and a day. Never the shop name. Removed by Reset learning and Erase Everything; kept by Delete history."),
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
        table("purpose_consents", Owner.CORE, A, Sensitivity.USER_AUTHORED, untilErase, true,
            "M1 foundation: purpose-bound consent (sync, backup, analytics, AI processing, support diagnostics). Empty; nothing writes it; no existing consent migrated"),
        table("liveness", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, Retention(RetentionRule.REPLACED_IN_PLACE), false),
        table("blind_periods", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, days(30), false),
        table("user_profile", Owner.CORE, A, Sensitivity.USER_AUTHORED, Retention(RetentionRule.REPLACED_IN_PLACE), true,
            "Name and date of birth, both OPTIONAL (hardening D-1); the email column is retired and always empty (blanked once after upgrade by Retention.run); never sent anywhere"),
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
                "moment_alerts", "birthday_reminders", "sunday_reset", "sunday_reset_day", "sunday_reset_minute", "letter_alerts", "lio_enabled", "lio_payments", "lio_idle", "lio_calendar", "rituals_coming_up", "relationship_suggestions",
                "contacts_only", "contacts_only_until", "contacts_only_starred",
                // Core Amendment D (app lock): two switches, off by default; no secret is stored.
                "app_lock_enabled", "screenshot_block",
                // Signed Lio Stage 1A R7 and its nine-month amendment R2: the five Experience Book settings, beside Lio's other switches [A17].
                "eb_schedule_enabled", "eb_cadence", "eb_rolling_start_month", "eb_fallback_tz", "eb_nine_month_anchor_year"),
            // Signed Lio Stage 1A R7 [B1], option (a), and the signed nine-month amendment R2 (section 5) for the fifth: the five
            // Experience Book keys are class A, device only, never a sync candidate, a named exception to this group's class B.
            // Erase removes them; Forget all keeps them (DEL-Q2; the amendment for the fifth).
            keyClass = setOf("eb_schedule_enabled", "eb_cadence", "eb_rolling_start_month", "eb_fallback_tz", "eb_nine_month_anchor_year").associateWith { A }),
        // owner-approved wording 24 Oct: the two-flags clause (A19-12(a) erratum, OWNER-A19-HELD-POINTS-1024).
        // A19 (Phase 2C condition 5c): the user's own list. Class I identifiers (a contact key and a name), so it has its own explicit row.
        Entry(Kind.DATASTORE_GROUP, "riyo_settings: Contacts-only list", Owner.CORE, B, Sensitivity.USER_AUTHORED, untilErase, true,
            "Contacts-only list (names and contact keys), sealed by SecretBox: user-chosen, at most 50 people, kept like rules. Erase removes it " +
                "(settings.eraseAll). Delete history keeps it. No phone number, email or photo is stored; starred contacts are read when needed and never stored; " +
                "the sealed list also holds two small flags: the Do Not Disturb guide was handled, and the last timer choice. Revoking the contacts permission clears the names and keeps the keys",
            keys = setOf("e_allowed_contacts")),
        Entry(Kind.DATASTORE_GROUP, "riyo_settings: operational state", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, untilErase, false,
            "Cursors, versions, flags and counters about this phone, including the moment Riyo first began watching notifications (observing_since: a time only, write-once, so Riyo never claims it saw earlier hours)",
            keys = setOf("capture_locked", "learning_reset_at", "onboarding_done", "profile_prompt_done", "attention_mode_since", "usage_cursor",
                "usage_first_measured", "usage_last_collected", "usage_measurement_version", "mode_history", "mode_history_since",
                "behaviour_suggestion_memory", "home_last_seen_at", "dio_last_looked_at", "flow_held_day", "flow_held_count", "life_last_step_count",
                "ingest_failed_day", "ingest_failed_count", "qs_tile_state", "relay_default_on_at", "observing_since")),
    ).map { it.copy(code = listOf("SettingsRepository.kt:\"riyo_settings\"")) }

    val preferencesAndFiles: List<Entry> = listOf(
        // WAL-KEEP Q-4 interim (a) (Master, CHOICE_LOG, the "WAL-KEEP plan R3 written" row): PROPOSED wording, owner approval pending
        Entry(Kind.FILE, "databases/riyo.db (+ -wal, -shm, -journal, .convert, .previous, .source, and set-aside .kept- files: empty files, files too short to be a database, and SQLite -shm index files)", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, untilErase, false,
            "The SQLCipher database holding every table above; each table keeps its own class",
            code = listOf("RiyoDatabase.kt:RiyoDatabase::class.java, name)", "DatabaseStorage.kt:getDatabasePath(name)", "FullBackup.kt:getDatabasePath(RiyoDatabase.NAME)")),
        // Contract v2.3 #50 (DRAFT wording): a restore of the full backup file.
        Entry(Kind.FILE, "files/restore/ (staged/ until the next start; before-<time>/ after it)", Owner.CORE, A, Sensitivity.SECRET, untilErase, false,
            "A restore of your full backup file: the restored database (still encrypted with its own key), its key and salt sealed by this phone's Keystore, " +
                "its Moment photos, voice notes, sealed letters and Riyo Year counts sealed by this phone's Keystore, " +
                "and the settings, until Riyo's next start puts them in place; then this phone's files from before the restore, kept aside, never deleted by Riyo",
            code = listOf("RestoreFiles.kt:filesDir", "EraseEverything.kt:RestoreFiles.ROOT")),
        Entry(Kind.FILE, "files/riyo_db.key", Owner.CORE, A, Sensitivity.SECRET, untilErase, false, "Database key, sealed by the Android Keystore",
            code = listOf("DatabaseStorage.kt:keyFileName", "EraseEverything.kt:KEY_FILE")),
        Entry(Kind.FILE, "files/riyo_id_salt", Owner.CORE, A, Sensitivity.SECRET, untilErase, false, "IdHash salt (G-01), sealed by the Keystore",
            code = listOf("Secrets.kt:SALT_FILE", "EraseEverything.kt:SALT_FILE")),
        Entry(Kind.SHARED_PREFERENCES, "shared_prefs/riyo_storage", Owner.CORE, A, Sensitivity.CONTENT_FREE, untilErase, false,
            "Storage health flags (data lost at, conversion stuck since, salt reset at/count, Keystore key made at/count, database key file discarded at/count" +
                ", encrypted database in use since, unencrypted copy left at/count" +   // X4: PROPOSED wording, owner approval pending
                ")",
            // Secrets.kt now records through DatabaseStorage.note (salt and key fix S2), so its own reference went with its prefs call.
            code = listOf("DatabaseStorage.kt:PREFS", "EraseEverything.kt:DatabaseStorage.PREFS")),
        Entry(Kind.SHARED_PREFERENCES, "shared_prefs/riyo_erase", Owner.CORE, A, Sensitivity.CONTENT_FREE,
            Retention(RetentionRule.REPLACED_IN_PLACE, note = "until acknowledged"), false, "The last Erase result: ok, what remains, when",
            code = listOf("EraseEverything.kt:(PREFS")),
        Entry(Kind.FILE, "files/pilot/health.log", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, days(30, "rolling, at most 400 lines"), false,
            "Riyo's content-free health log (kind + short detail, never content; also the duration and counts of the shade recount: numbers only; and the tag relay_expiry_timeout, no payload; and relay_represent_ms: milliseconds and counts only, for a slow or cut-short relay refresh" + // owner-approved wording 25 Oct
                "; and storage_open_ms: milliseconds only, for a start-up storage open of 2 seconds or more" +   // X3 step 1: PROPOSED wording, owner approval pending
                "); written by every build; leaves the phone only inside a pilot report in a debug build", // owner-approved wording 25 Oct
            code = listOf("PilotLog.kt:\"pilot/health.log\"", "EraseEverything.kt:filesDir, \"pilot\"")),
        Entry(Kind.FILE, "files/pilot/liveness.log", Owner.CORE, A, Sensitivity.CONTENT_FREE, Retention(RetentionRule.REPLACED_IN_PLACE, note = "last 200 lines"), false,
            "When and why Riyo recorded not seeing (reason, minutes, process age) and the previous process exit code; no package or content",
            code = listOf("LivenessLog.kt:\"pilot/liveness.log\"", "EraseEverything.kt:filesDir, \"pilot\"")),
        Entry(Kind.FILE, "files/pilot/usage.tsv", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, days(30, "rolling"), false,
            "DEBUG BUILDS ONLY (developer-tools source set; release deletes it if an older build left one): pilot opens and minutes in Riyo, screen route patterns",
            code = listOf("PilotUsage.kt:\"pilot/usage.tsv\"", "EraseEverything.kt:filesDir, \"pilot\"")),
        Entry(Kind.FILE, "cache/pilot/", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, Retention(RetentionRule.REPLACED_IN_PLACE), false,
            "DEBUG BUILDS ONLY (developer-tools source set): the counts-only pilot report, written when the tester asks to share it (Riyo sends nothing)",
            code = listOf("PilotReporter.kt:cacheDir, \"pilot\"", "EraseEverything.kt:listOf(\"pilot\", \"cards\")")),
        // v1.1 Moments bundle (DRAFT wording).
        Entry(Kind.FILE, "files/moment-photos/<moment uid>", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "A Moment's photo, one at most, that you picked with the system photo picker: re-drawn (at most 1600 px, no EXIF, so no place or camera details) " +
                "and sealed by the Android Keystore; goes when you forget its Moment, forget everything, or erase; in your full backup file",
            code = listOf("MomentPhotos.kt:filesDir, DIR", "EraseEverything.kt:MomentPhotos.DIR")),
        // Contract v2.3 #51 (b) (DRAFT wording).
        Entry(Kind.FILE, "files/letters/<letter uid>", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "A letter you sealed until a day you chose: its words, the day it was written and opens, the person you addressed it to (if any) and whether " +
                "to tell you when it opens; sealed by the Android Keystore; goes when you forget it or erase; in your full backup file",
            code = listOf("SealedLetters.kt:filesDir, DIR", "EraseEverything.kt:SealedLetters.DIR")),
        // Contract v2.3 #53 (DRAFT wording).
        Entry(Kind.FILE, "files/moment-voices/<moment uid>", Owner.LIO, B, Sensitivity.USER_AUTHORED, userDeletes, true,
            "A Moment's voice note, one at most, that you recorded in Lio (a minute at most): recorded straight into memory, never transcribed or " +
                "analysed, and sealed by the Android Keystore; goes when you forget its Moment, forget everything, or erase; in your full backup file",
            code = listOf("MomentVoices.kt:filesDir, DIR", "EraseEverything.kt:MomentVoices.DIR")),
        // Contract v2.3 #52 (DRAFT wording).
        Entry(Kind.FILE, "files/year-counts/ledger", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, days(396, "13 months"), false,
            "Riyo Year's counts: for each day, how many deliveries, rides, trips, payments and other events ended and how; " +
                "never words, amounts, merchants, apps or names; sealed by the Android Keystore; event counts go when you delete history; " +
                "goes when you erase; in your full backup file",
            code = listOf("YearCounts.kt:File(context.filesDir, DIR)", "EraseEverything.kt:YearCounts.DIR")),
        Entry(Kind.FILE, "cache/cards/riyo-moment-postcard.png", Owner.LIO, A, Sensitivity.USER_AUTHORED, Retention(RetentionRule.REPLACED_IN_PLACE), false,
            "A Moment's postcard: its sky, its name (never your words) and its date; drawn when you ask to send it, you share it yourself (Riyo sends nothing)",
            code = listOf("MomentPostcards.kt:cacheDir, \"cards\"", "EraseEverything.kt:cacheDir, \"cards\"", "EraseEverything.kt:listOf(\"pilot\", \"cards\")")),
        Entry(Kind.FILE, "cache/cards/riyo-birthday-card.png", Owner.LIO, A, Sensitivity.USER_AUTHORED, Retention(RetentionRule.REPLACED_IN_PLACE), true,
            "Your birthday card (Gate C): name + day + month; you share it yourself (Riyo sends nothing)",
            code = listOf("BirthdayCards.kt:cacheDir, \"cards\"", "EraseEverything.kt:cacheDir, \"cards\"", "EraseEverything.kt:listOf(\"pilot\", \"cards\")")),
    )

    /** M1 Data Copy Register: copies outside Riyo's own files, in memory or held by Android. Inventory only (no remediation in M1). */
    val copies: List<Entry> = listOf(
        Entry(Kind.MEMORY, "memory: active notification cache", Owner.DIO, A, Sensitivity.THIRD_PARTY_CONTENT, Retention(RetentionRule.PROCESS_LIFETIME), false,
            "ActiveNotificationCache: what is in the shade now; cleared by Erase"),
        Entry(Kind.MEMORY, "memory: app identity and loudness caches", Owner.DIO, A, Sensitivity.PERSONAL_DERIVED, Retention(RetentionRule.PROCESS_LIFETIME), false,
            "AppIdentityResolver, AppLoudness; cleared by Erase"),
        Entry(Kind.MEMORY, "memory: relay state", Owner.DIO, A, Sensitivity.THIRD_PARTY_CONTENT, Retention(RetentionRule.PROCESS_LIFETIME), false,
            "RelayPoster: what Riyo has re-posted; reset by Erase"),
        Entry(Kind.SYSTEM_COPY, "system: Riyo's own notifications in the shade", Owner.CORE, A, Sensitivity.THIRD_PARTY_CONTENT, Retention(RetentionRule.SYSTEM_HELD), false,
            "Relay, alerts, summary: copies may show message text; the one summary shows names, kind and elapsed time while unlocked and a generic line on the lock screen (nothing new is stored). Erase cancels all"),
        Entry(Kind.SYSTEM_COPY, "system: home-screen widget", Owner.CORE, A, Sensitivity.PERSONAL_DERIVED, Retention(RetentionRule.SYSTEM_HELD), false,
            "A title and one line from the summary; refreshed by Erase"),
        Entry(Kind.SYSTEM_COPY, "system: Recents thumbnail", Owner.CORE, A, Sensitivity.THIRD_PARTY_CONTENT, Retention(RetentionRule.SYSTEM_HELD), false,
            "Android keeps a picture of the last screen; no screen-capture protection is set (deferred: a separate privacy/security decision)"),
        Entry(Kind.SYSTEM_COPY, "system: logcat", Owner.CORE, A, Sensitivity.CONTENT_FREE, Retention(RetentionRule.SYSTEM_HELD), false,
            "Storage and background-task warnings with exception types; readable only over adb; no notification content is logged"),
    )

    /**
     * M1 tiers (owner decisions 2026-10-07). T4 only for highest sensitivity, special-category, third-party or high-risk data:
     * relationship data, health/body, raw location, raw notification text and sender identifiers, keys. Moments with
     * user-authored Place/Activity labels are T3 (decision Q3). Anything ambiguous is listed in [REVIEW], not invented.
     */
    private val TIERS: Map<String, Tier> = mapOf(
        "notifications" to Tier.T4_HIGHEST, "reminders" to Tier.T3_PERSONAL_CONTENT, "rule_log" to Tier.T2_BEHAVIOURAL,
        "spaces" to Tier.T3_PERSONAL_CONTENT, "rules" to Tier.T4_HIGHEST, "daily_stats" to Tier.T2_BEHAVIOURAL, "capture_class_days" to Tier.T2_BEHAVIOURAL,
        "corrections" to Tier.T4_HIGHEST, "behavior" to Tier.T4_HIGHEST, "event_ledger" to Tier.T2_BEHAVIOURAL, "source_days" to Tier.T4_HIGHEST,
        "usage_sessions" to Tier.T2_BEHAVIOURAL, "usage_days" to Tier.T2_BEHAVIOURAL, "usage_app_days" to Tier.T2_BEHAVIOURAL,
        "behaviour_days" to Tier.T2_BEHAVIOURAL, "behaviour_goals" to Tier.T3_PERSONAL_CONTENT, "behaviour_experiments" to Tier.T3_PERSONAL_CONTENT,
        "lio_memories" to Tier.T3_PERSONAL_CONTENT, "user_labels" to Tier.T3_PERSONAL_CONTENT, "moment_labels" to Tier.T3_PERSONAL_CONTENT,
        "lio_candidates" to Tier.T4_HIGHEST, "people" to Tier.T4_HIGHEST, "life_moments" to Tier.T4_HIGHEST, "relationship_context" to Tier.T4_HIGHEST, "moment_people" to Tier.T4_HIGHEST,
        "memory_star" to Tier.T3_PERSONAL_CONTENT, "book_exclusion" to Tier.T3_PERSONAL_CONTENT, "collection" to Tier.T3_PERSONAL_CONTENT,
        "collection_member" to Tier.T3_PERSONAL_CONTENT,
        "mio_recurring" to Tier.T3_PERSONAL_CONTENT, "mio_recurring_payments" to Tier.T3_PERSONAL_CONTENT, "mio_recurring_dismissed" to Tier.T2_BEHAVIOURAL,
        "relationship_intentions" to Tier.T4_HIGHEST, "intention_people" to Tier.T4_HIGHEST, "relationship_anchors" to Tier.T4_HIGHEST,
        "anchor_people" to Tier.T4_HIGHEST, "relationship_suggestion_suppressions" to Tier.T3_PERSONAL_CONTENT,
        "rio_circles" to Tier.T4_HIGHEST, "rio_circle_members" to Tier.T4_HIGHEST,
        "life_days" to Tier.T2_BEHAVIOURAL, "life_snapshots" to Tier.T2_BEHAVIOURAL, "life_recognitions" to Tier.T2_BEHAVIOURAL,
        "step_hours" to Tier.T4_HIGHEST, "mirror_weeks" to Tier.T2_BEHAVIOURAL, "mirror_statements" to Tier.T2_BEHAVIOURAL,
        "mirror_not_true" to Tier.T3_PERSONAL_CONTENT, "mirror_template_off" to Tier.T3_PERSONAL_CONTENT, "mirror_notes" to Tier.T3_PERSONAL_CONTENT,
        "evidence_links" to Tier.T1_OPERATIONAL, "evidence_items" to Tier.T2_BEHAVIOURAL, "coverage_intervals" to Tier.T2_BEHAVIOURAL,
        "coverage_transitions" to Tier.T2_BEHAVIOURAL, "evidence_outbox" to Tier.T1_OPERATIONAL, "consent_registry" to Tier.T3_PERSONAL_CONTENT,
        "purpose_consents" to Tier.T3_PERSONAL_CONTENT, "liveness" to Tier.T2_BEHAVIOURAL, "blind_periods" to Tier.T2_BEHAVIOURAL,
        "user_profile" to Tier.T3_PERSONAL_CONTENT,
        "riyo_settings: sealed personal values" to Tier.T4_HIGHEST, "riyo_settings: legacy plaintext keys" to Tier.T4_HIGHEST,
        "riyo_settings: installation identifiers" to Tier.T1_OPERATIONAL, "riyo_settings: your preferences" to Tier.T3_PERSONAL_CONTENT,
        "riyo_settings: operational state" to Tier.T2_BEHAVIOURAL,
        "riyo_settings: Contacts-only list" to Tier.T4_HIGHEST,
        // WAL-KEEP Q-4 interim (a): the same text as the database row above. PROPOSED wording, owner approval pending
        "databases/riyo.db (+ -wal, -shm, -journal, .convert, .previous, .source, and set-aside .kept- files: empty files, files too short to be a database, and SQLite -shm index files)" to Tier.T4_HIGHEST, "files/riyo_db.key" to Tier.T4_HIGHEST,
        "files/riyo_id_salt" to Tier.T4_HIGHEST, "cache/cards/riyo-moment-postcard.png" to Tier.T3_PERSONAL_CONTENT, "files/moment-photos/<moment uid>" to Tier.T3_PERSONAL_CONTENT, "files/letters/<letter uid>" to Tier.T3_PERSONAL_CONTENT, "files/year-counts/ledger" to Tier.T2_BEHAVIOURAL, "files/moment-voices/<moment uid>" to Tier.T3_PERSONAL_CONTENT, "files/restore/ (staged/ until the next start; before-<time>/ after it)" to Tier.T4_HIGHEST, "shared_prefs/riyo_storage" to Tier.T1_OPERATIONAL, "shared_prefs/riyo_erase" to Tier.T1_OPERATIONAL,
        "files/pilot/health.log" to Tier.T2_BEHAVIOURAL, "files/pilot/liveness.log" to Tier.T1_OPERATIONAL, "files/pilot/usage.tsv" to Tier.T2_BEHAVIOURAL, "cache/pilot/" to Tier.T2_BEHAVIOURAL,
        "cache/cards/riyo-birthday-card.png" to Tier.T3_PERSONAL_CONTENT,
        "memory: active notification cache" to Tier.T4_HIGHEST, "memory: app identity and loudness caches" to Tier.T2_BEHAVIOURAL,
        "memory: relay state" to Tier.T4_HIGHEST, "system: Riyo's own notifications in the shade" to Tier.T4_HIGHEST,
        "system: home-screen widget" to Tier.T3_PERSONAL_CONTENT, "system: Recents thumbnail" to Tier.T4_HIGHEST, "system: logcat" to Tier.T1_OPERATIONAL,
    )

    /** Provisional tiers, flagged for owner review rather than decided here. */
    private val REVIEW: Map<String, String> = mapOf(
        "mio_recurring" to "a merchant name with an amount that outlives the 30-day notification limit; T3 pending the owner's review of the contract rows (A22-33, addendum section 7)",
        "mio_recurring_payments" to "per-item amounts of a named merchant, up to 6 per record, not limited in time; T3 pending review (A22-33)",
        "lio_memories" to "placeKey / placeLabel can hold a merchant name taken from a payment notification (not user-authored, not raw location); T3 pending review",
        "files/moment-voices/<moment uid>" to "your own voice, possibly with other people's; T3 pending review",
        "files/letters/<letter uid>" to "your own words, possibly about a named person in your directory (who Riyo never contacts); T3 pending review",
        "files/moment-photos/<moment uid>" to "a photo can show faces, people and places (never read by Riyo, never evidence); T3 pending review",
        "lio_candidates" to "built from payment-notification merchants and calendar events (third-party, money-derived); T4 pending review",
        "user_profile" to "identity (optional name and optional full date of birth; no email) is not in the approved T4 list; T3 pending review",
        "riyo_settings: installation identifiers" to "pseudonymous per-install IDs (pilot ID appears in shared pilot reports); T1 pending review",
    )

    val all: List<Entry> get() = tables + settings + preferencesAndFiles + copies

    /** For the test: every tier key must name a real entry. */
    internal val tierNames: Set<String> get() = TIERS.keys
    internal val reviewNames: Set<String> get() = REVIEW.keys
}
