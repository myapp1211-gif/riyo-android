package com.riyo.app

import android.app.Application
import android.content.Context
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.AndroidContactLookup
import com.riyo.app.data.repository.AndroidUsageSource
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.NotificationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

/** Manual dependency container. Small enough that Hilt would add more than it saves. */
/** How the database was opened (Contract v4 Decision 7). [problem] non-null = Riyo stops in an explicit error state. */
class StorageOpen(val database: RiyoDatabase, val problem: StorageProblem?)

/**
 * X3 + Y3 step 1: the health line for a start-up storage open of [SLOW_STORAGE_OPEN_MS] or more, or null. Milliseconds only:
 * [saltMs] the salt (one Keystore round trip), [openMs] the database key, probe and version read, [roomMs] Room's open and migrations.
 */
internal fun storageOpenLine(totalMs: Long, saltMs: Long, openMs: Long, roomMs: Long): String? =
    if (totalMs < SLOW_STORAGE_OPEN_MS) null else "total_ms=$totalMs salt_ms=$saltMs open_ms=$openMs room_ms=$roomMs"
internal const val SLOW_STORAGE_OPEN_MS = 2_000L

/** Y3: runs [block] and hands its duration in milliseconds to [out]. */
private inline fun <T> timed(out: (Long) -> Unit, block: () -> T): T {
    val t = android.os.SystemClock.elapsedRealtime(); return block().also { out(android.os.SystemClock.elapsedRealtime() - t) }
}

/** Why storage can't be used, and the truthful sentence for it (Contract v4 Decision 7). */
/**
 * Why Riyo isn't running. [shortfallBytes]: free space still needed (INSUFFICIENT_STORAGE). [stuckSince]: SD-1, when
 * Riyo first failed to finish encrypting data still unencrypted on the phone (null when nothing unencrypted waits).
 */
data class StorageProblem(
    val kind: com.riyo.app.data.local.StorageFailure,
    val message: String,
    val shortfallBytes: Long? = null,
    val stuckSince: Long? = null,
)

/**
 * [settingsStore]: where the settings live. null = the app's own DataStore file (always, in the app). Tests may pass an in-memory
 * store so a settings write cannot be dropped by a disk error (see [SettingsRepository]: a write that fails on disk is dropped).
 */
class AppContainer(context: Context, opened: StorageOpen, settingsStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>? = null) {
    val appContext: Context = context.applicationContext
    /** Encrypted at rest, always. On failure the database is an empty one in memory and capture stays off: never plaintext on disk. */
    val storage = DatabaseStorage(context)
    val database: RiyoDatabase = opened.database
    val storageProblem: StorageProblem? = opened.problem
    /**
     * Contract v4 Decision 7, after the open (owner's answers S1-S6, 26 Nov 2026): the first screen read that failed in this process.
     * An explicit state shown in place of every screen; nothing is deleted and nothing opens unencrypted. Try again = a fresh process.
     */
    val reads = com.riyo.app.data.local.StorageReads()
    /**
     * S3 (owner, 26 Nov 2026): notification capture and the relay run only while storage opened AND no read of it has failed in this
     * process, as they already stop when storage can't be opened. A read failure pauses both until Try again starts a fresh process.
     */
    fun storageUsable(): Boolean = storageProblem == null && reads.problem.value == null
    val settings = settingsStore?.let { SettingsRepository(context, it) } ?: SettingsRepository(context)
    /** Contract v2.3 #50: the full backup file (saved and restored only when the user asks). */
    val fullBackup by lazy { com.riyo.app.data.backup.FullBackup(appContext, database, settings, storage, photos = momentPhotos, letters = sealedLetters, year = yearCounts, voices = momentVoices) }
    /** Optional contacts check; follows the "Recognise saved contacts" setting. */
    val contacts = AndroidContactLookup(context)
    /**
     * A19 Contacts only: who the user allowed, resolved in memory off the main thread (never per notification). Revoking the contacts
     * permission clears the name snapshots (keys stay); the set refreshes the stored names it resolves.
     */
    val contactsSource = com.riyo.app.data.repository.AndroidContactsSource(context)
    val allowed = com.riyo.app.data.repository.AllowedContacts(contactsSource,
        onPermissionLost = { appScope.launch { runCatching { settings.clearAllowedNames() } } },
        onNames = { names -> appScope.launch { runCatching { settings.updateAllowedNames(names) } } })
    val repository = NotificationRepository(database, settings, contacts = contacts, captureAllowed = { storageUsable() }, allowed = allowed,
        shade = { keys -> com.riyo.app.service.RiyoNotificationListener.tidy(keys) },
        relayRefresh = { pkgs -> relay.refreshLater(pkgs) })
    /** Riyo relay: Riyo's own notifications for what it moved out of the shade (docs/RIYO_RELAY_ALGORITHM.md). */
    /** Contract v4 Decision 5: the retention table, applied at start and on every listener connect. */
    val retention by lazy { com.riyo.app.data.repository.Retention(database, settings, repository, mioRecurring) }
    /** A22: the subscription and AutoPay records the owner chose to keep. Nothing is stored unless the owner says so. */
    val mioRecurring by lazy { com.riyo.app.data.repository.MioRecurringRepository(database) }
    /** Mio MB-2 (S-17): the one in-memory Mio visit (Show amounts, the visit's "Not now", the last section read). Never saved. */
    val mioVisit = com.riyo.app.ui.mio.recurring.MioVisit()
    /** Contract v4 Decision 9: liveness, unobserved intervals, the one trust notification per loss. */
    val visibility = com.riyo.app.data.repository.VisibilityRepository(database,
        notify = { p -> com.riyo.app.service.TrustNotice.post(context.applicationContext, p) },
        inRiyo = { com.riyo.app.service.AppForeground.visible },
        exits = { com.riyo.app.service.ProcessExits.recent(appContext) },
        ring = object : com.riyo.app.data.repository.VisibilityRepository.Ring {
            override fun blind(reason: String, minutes: Long) = com.riyo.app.service.LivenessLog.blind(reason, minutes, com.riyo.app.service.LivenessLog.processAgeMs())
            override fun suspendNotCounted(minutes: Long) = com.riyo.app.service.LivenessLog.suspendNotCounted(minutes, com.riyo.app.service.LivenessLog.processAgeMs())
            override fun shortExit(seconds: Long) = com.riyo.app.service.LivenessLog.shortExit(seconds, com.riyo.app.service.LivenessLog.processAgeMs())
            override fun storagePause(at: Long) = com.riyo.app.service.LivenessLog.storagePause(at)
        },
        readsOk = { reads.problem.value == null },
        storagePauses = { com.riyo.app.service.LivenessLog.storagePauses() })
    val relay: com.riyo.app.service.RelayPoster by lazy { com.riyo.app.service.RelayPoster(context.applicationContext, repository, appScope, awaitsStartupReconciliation = true,
        expiryAlarm = { at -> com.riyo.app.service.RelayExpiryClock.schedule(context.applicationContext, at) },
        shadeProvider = { com.riyo.app.service.ShadeRefresher.compute(context.applicationContext) },
        calmStillTrue = { basis -> com.riyo.app.service.ShadeRefresher.calmStillTrue(context.applicationContext, basis) },
        readsFailed = { reads.problem.value != null }) }
    /** Phase 3A: Behaviour measurement (Android usage records → sessions → days), local only. */
    val behaviour = BehaviourRepository(database, settings, AndroidUsageSource(context))
    /** App names and declared categories (for Srio). */
    val apps: com.riyo.app.data.repository.AppInfoSource = com.riyo.app.data.repository.AndroidAppInfo(context)
    /** Phase 3C: goals and experiments the user chose (nothing here changes the phone by itself). */
    val change = com.riyo.app.data.repository.ChangeRepository(database, settings)
    /** Phase 5A: the content-free ledger (events and per-source days) that outlives retention. */
    val ledger = com.riyo.app.data.repository.LedgerRepository(database)
    /** Life Tree: daily aggregates, cached life states and recognition (all local). */
    /** Health Connect: optional, read only with the user's permission (Riyo access). */
    val health = com.riyo.app.data.repository.AndroidHealthData(context)
    val life = com.riyo.app.data.repository.LifeRepository(database, settings, behaviour, repository, change, health)
    /** Life 4A: people and the moments that matter (confirmed by the user; contacts read only on request). */
    val people = com.riyo.app.data.repository.PeopleRepository(database, settings, com.riyo.app.data.repository.AndroidContactDates(context))
    /** Gate 3, RIO: user-authored relationship context, keyed by the Core Person uid. */
    val relationships = com.riyo.app.data.repository.RelationshipRepository(database)
    /** Gate 3, Riyo Core: removes sealed (deleted) people 7 days later, at start and on foreground only. */
    val personPurge = com.riyo.app.data.repository.PersonPurge(database, relationships)
    /** Contract v1.9: your profile (name, date of birth, email), on this phone only. */
    val profile = com.riyo.app.data.repository.ProfileRepository(database)
    /** Lio: possible real-life moments and the experiences the user confirmed (opt-in; local only). */
    val lio = com.riyo.app.data.repository.LioRepository(database, settings, { repository.observeAll().first() }, com.riyo.app.data.repository.AndroidCalendarSource(context))
    /** Signed Lio Stage 1A R7: stars, left-out marks, collections and the four Experience Book settings (Lio only). */
    val lioCentre = com.riyo.app.data.repository.LioCentreRepository(database, settings)
    /** v1.1 Moments bundle: one photo per Moment, sealed by the Keystore (see MomentPhotos). */
    val momentPhotos by lazy { com.riyo.app.data.repository.MomentPhotos.of(appContext) }
    /** Contract v2.3 #53: one voice note per Moment, sealed by the Keystore (see MomentVoices). */
    val momentVoices by lazy { com.riyo.app.data.repository.MomentVoices.of(appContext) }
    /** Contract v2.3 #51 (b): sealed letters, sealed by the Keystore (see SealedLetters). */
    val sealedLetters by lazy { com.riyo.app.data.repository.SealedLetters.of(appContext) }
    /** Contract v2.3 #52: the content-free counts ledger for Riyo Year, sealed by the Keystore (see YearCounts). */
    val yearCounts by lazy { com.riyo.app.data.repository.YearCounts.of(appContext) }
    suspend fun updateYearCounts(now: Long = System.currentTimeMillis()) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val zone = java.time.ZoneId.systemDefault()
        val installedAt = runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).firstInstallTime }.getOrDefault(0L)
        val floor = installedAt.takeIf { it > 0L }?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        yearCounts.update(ledger.endedSince(now = now), now, zone, floor)
    }
    /**
     * Phase 2A (docs/PHASE2A_PLAN.md): the Shared Life Event Layer. Content-free evidence, coverage and consent; it never
     * outlives its sources and never reads location. Not run while storage is in its failure state.
     */
    val evidence by lazy {
        com.riyo.app.data.repository.EvidenceRepository(database,
            retentionDays = { settings.current().retentionDays },
            dioPermitted = {
                storageUsable() && com.riyo.app.service.NotificationAccess.isGranted(appContext) &&      // M-1: not while a read has failed
                    settings.current().let { it.processingEnabled && !it.captureLocked }
            },
            fioPermitted = { behaviour.hasAccess() },
            log = { kind, detail -> com.riyo.app.service.PilotLog.event(kind, detail) })
    }
    /** Phase 2C-1 (docs/PHASE2C1_PLAN.md): the Life Mirror. Pull-only: generated on first view; nothing runs on its own. */
    val mirror by lazy { com.riyo.app.data.repository.MirrorRepository(database, evidence) }
    /** Pilot: the counts-only report the tester can look at and share themselves. */
    val pilot: com.riyo.app.data.repository.PilotReporter by lazy { com.riyo.app.data.repository.PilotReporter(context.applicationContext, this) }
    /** App-lifetime scope for fire-and-forget work that must outlive a screen. */
    // Background upkeep (ledger, widget, alarms) must never crash the app: failures are logged and contained.
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        android.util.Log.w("Riyo", "Background task failed", e)
    })

    /**
     * Core Amendment D (app lock), Riyo Core. One per process: a restart of the phone or of Riyo's process always starts locked.
     * It reads only its two switches and never touches the database or any key (clause (6)).
     */
    val appLock = com.riyo.app.service.AppLockController(settings.lockPrefs, { settings.setAppLock(it) }, { settings.setScreenshotBlock(it) },
        appScope, android.os.SystemClock::elapsedRealtime)

    /** A22: attaches a stored payment to the owner's record. Not a listener and not a startup step: it runs only when a row is stored, and only if the owner has any record. */
    val mioRecurringIngest by lazy {
        com.riyo.app.data.repository.MioRecurringIngest(mioRecurring, { from, to -> repository.rowsBetween(from, to) }, { java.time.LocalDate.now() })
    }

    init {
        // Assigning a callback starts nothing. The work runs on the application scope, inside runCatching, after ingestion.
        repository.onRowStored = { rowId, postedAt -> appScope.launch { runCatching { mioRecurringIngest.onStored(rowId, postedAt) } } }
    }
}

open class RiyoApplication : Application() {
    lateinit var container: AppContainer
        private set

    /**
     * Contract v4 Decision 7: the device-local hash salt and the encrypted database. Any failure is an explicit error
     * state (an empty in-memory database, capture off), never a plaintext fallback. Tests replace this (Robolectric has
     * no Keystore and no SQLCipher).
     */
    protected open fun openStorage(): StorageOpen {
        val started = android.os.SystemClock.elapsedRealtime()
        val salt = runCatching { com.riyo.app.data.local.IdHash.loadOrCreate(this) }.getOrNull()
        val saltMs = android.os.SystemClock.elapsedRealtime() - started
        var openMs = 0L; var roomMs = 0L
        val problem: StorageProblem?
        val storage = DatabaseStorage(this)
        val db = if (salt == null) {
            // The salt is sealed by the Keystore too: unavailable now, never treated as lost.
            // X4b + Y4: a stale unencrypted copy beside an encrypted database already in use doesn't mean "not encrypted" (no SD-1 clock).
            problem = if (storage.plaintextWaiting()) {
                storage.noteStuck()
                StorageProblem(com.riyo.app.data.local.StorageFailure.CONVERSION_PENDING, "Riyo's encryption key isn't available yet, so your data hasn't been encrypted.",
                    stuckSince = storage.stuckSince)
            } else StorageProblem(com.riyo.app.data.local.StorageFailure.ENCRYPTED_UNAVAILABLE, "Riyo's encryption key is unavailable right now. Nothing was deleted.")
            null
        } else when (val r = timed({ openMs = it }) { storage.open() }) {                 // Y3: database key + probe + version
            // DP-2 (D-S2): open Room NOW so a failed upgrade is a visible MIGRATION_FAILED state (original file kept, capture off),
            // not a later crash. NOTE: this puts the migration cost on the start-up path; it was not measured (no device run).
            is DatabaseStorage.Opened.Ready -> when (val o = timed({ roomMs = it }) { com.riyo.app.data.local.guardedFirstOpen { RiyoDatabase.create(this, r.passphrase).also { it.openHelper.writableDatabase } } }) {   // Y3: Room open + migrations
                is com.riyo.app.data.local.FirstOpen.Opened -> { problem = null; o.value }
                is com.riyo.app.data.local.FirstOpen.Failed -> {
                    android.util.Log.w("RiyoApp", "The database could not be opened after the update; nothing was deleted", o.cause)
                    problem = StorageProblem(o.kind, o.reason); null
                }
            }
            is DatabaseStorage.Opened.Failed -> { problem = StorageProblem(r.kind, r.reason, r.shortfallBytes, storage.stuckSince); null }
        }
        salt?.let { com.riyo.app.data.local.IdHash.install(it) }
        // X3: this runs on the main thread. A slow open leaves one numbers-only health line (no content, no names, no keys).
        storageOpenLine(android.os.SystemClock.elapsedRealtime() - started, saltMs, openMs, roomMs)?.let { com.riyo.app.service.PilotLog.event("storage_open_ms", it) }
        return StorageOpen(db ?: androidx.room.Room.inMemoryDatabaseBuilder(this, RiyoDatabase::class.java).build(), problem)
    }

    /** Where settings are kept. The app always uses its own DataStore file (null); tests may replace this. */
    protected open fun openSettingsStore(): androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>? = null

    override fun onCreate() {
        super.onCreate()
        com.riyo.app.service.PilotLog.init(this)
        com.riyo.app.service.PilotCrashHook.install()   // debug builds only; the release stub does nothing
        com.riyo.app.service.PilotUsage.init(this)
        com.riyo.app.service.LivenessLog.init(this)
        // Contract v2.3 #50: a confirmed restore's files go in place before the salt and the database are opened.
        com.riyo.app.data.backup.FullBackup.applyFilesAtStart(this)
        container = AppContainer(this, openStorage(), openSettingsStore())
        // ...and its settings before anything reads them (sealed values were already sealed by this phone).
        kotlinx.coroutines.runBlocking { runCatching { com.riyo.app.data.backup.FullBackup.applySettingsAtStart(this@RiyoApplication, container.settings) } }
        com.riyo.app.service.AppLockScreens.watchScreenOff(this, container.appLock)
        // Contract v4: plaintext settings from older versions are sealed and hashed once, before anything reads them.
        kotlinx.coroutines.runBlocking { runCatching { container.settings.migrateToV4() } }
        runCatching { com.riyo.app.service.RiyoChannels.retireOld(this) }
        container.appScope.launch { container.settings.settings.collect { container.contacts.enabled = it.useContacts; com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames = it.hideNames
            // 0.57.2: the rebind watchdog follows pause/lock (idempotent; cancelled while paused, locked or erased).
            runCatching { com.riyo.app.service.RebindWatchdog.sync(this@RiyoApplication, com.riyo.app.domain.engine.CaptureClassifier.isPaused(it.processingEnabled, it.captureLocked)) } } }
        // Phase 3B: from now on, mode periods are recorded (so focus time can be measured).
        container.appScope.launch { container.settings.startModeHistory() }
        // S1 (N1): the "Don't collect" packages for skipped posts, kept in memory from the rules Flow.
        container.repository.watchExclusions(container.appScope)
        // Gate 3, Riyo Core: finish removing people deleted 7+ days ago (also on every foreground, MainActivity).
        container.appScope.launch { runCatching { container.personPurge.run() } }
        // Signed M5 R6 RK-2 (RK-10 B, RK-11 a): the one-time re-key of the kept A22 records to the Q-I key, tried at the first start
        // of this process whatever started it. Every A22 path that attaches a payment or compares a key also waits for this try.
        // A failure changes nothing and is tried again at the next process start; nothing is shown, scheduled or written about it.
        if (container.storageProblem == null) container.appScope.launch { runCatching { container.mioRecurring.ensureQiKeysTried() } }
        // RIO contract v2.0 (Gate 2): the removed sender suggestions leave no declined keys (salted hashes of sender names) behind.
        container.appScope.launch {
            runCatching {
                val p = com.riyo.app.domain.people.LifeMoments.SENDER_DECLINE_PREFIX
                if (container.settings.current().noticedDeclined.any { it.startsWith(p) }) container.settings.clearNoticed(p)
            }
        }
        // Phase 4F: keep the home-screen widget current (only when one exists), and keep the calm summary scheduled.
        container.appScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            container.repository.observeAll().debounce(1_500).collect { items ->
                runCatching { container.ledger.sync(items.filter { !it.isDemo }) }
                // Contract v2.3 #52: the Riyo Year counts follow the event ledger (content-free: day, kind, how it ended, count).
                if (container.storageProblem == null) runCatching { container.updateYearCounts() }
                // Phase 2A: publish what the triggers queued with these writes.
                if (container.storageProblem == null) runCatching { container.evidence.processDue() }
                runCatching { com.riyo.app.service.RiyoWidget.refresh(this@RiyoApplication) }
            }
        }
        // S6 (owner, 26 Nov 2026): when a screen read fails, the widget and the shade summary say so at once (the tiles when next shown).
        container.appScope.launch {
            container.reads.problem.first { it != null }
            runCatching { container.relay.requestShade(urgent = true) }
            runCatching { com.riyo.app.service.RiyoWidget.refresh(this@RiyoApplication) }
        }
        // M-1 R2 (owner, 26 Nov 2026): from the moment a storage read fails Riyo can't see: an unobserved period opens at the failure
        // time and the next good start closes it. Its own job, so a slow database never delays S6. Not when storage couldn't open.
        if (container.storageProblem == null) container.appScope.launch {
            val p = container.reads.problem.first { it != null } ?: return@launch
            runCatching { container.visibility.onStorageReadFailed(p.at) }
        }
        // Phase 2A: Android reports a Usage access switch at the moment it happens (while Riyo runs); coverage follows it.
        if (container.storageProblem == null) runCatching {
            getSystemService(android.app.AppOpsManager::class.java)?.startWatchingMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, packageName) { _, _ ->
                container.appScope.launch { runCatching { container.evidence.checkPermissions() } }
            }
        }
        // Life Tree: the optional step counter follows the user's choice.
        container.appScope.launch {
            container.settings.settings.map { it.stepsEnabled }.distinctUntilChanged().collect { on ->
                runCatching { com.riyo.app.service.StepTracker.update(this@RiyoApplication, on) }
            }
        }
        // Life 4A: a moment you remembered reaches you once, on the day (rescheduled whenever moments or the setting change).
        container.appScope.launch {
            kotlinx.coroutines.flow.combine(container.people.observeMoments(), container.settings.settings.map { it.momentAlerts }.distinctUntilChanged()) { m, on -> m to on }
                .collect { runCatching { com.riyo.app.service.MomentAlerts.schedule(this@RiyoApplication) } }
        }
        // Contract v1.9: your own birthday, rescheduled whenever your profile or the switch changes.
        container.appScope.launch {
            kotlinx.coroutines.flow.combine(container.profile.observe(), container.settings.settings.map { it.birthdayReminders }.distinctUntilChanged()) { p, on -> p to on }
                .collect { runCatching { com.riyo.app.service.BirthdayAlerts.schedule(this@RiyoApplication) } }
        }
        // Contract v2.3 #51 (a): the Sunday Reset, rescheduled whenever its switch, day or time changes (and at every start).
        container.appScope.launch {
            container.settings.settings.map { Triple(it.sundayReset, it.sundayResetDay, it.sundayResetMinute) }.distinctUntilChanged()
                .collect { runCatching { com.riyo.app.service.SundayResetAlerts.schedule(this@RiyoApplication) } }
        }
        // Contract v2.3 #51 (b): a sealed letter's opening day, rescheduled whenever the letters or the switch change.
        container.appScope.launch {
            kotlinx.coroutines.flow.combine(container.sealedLetters.changes, container.settings.settings.map { it.letterAlerts }.distinctUntilChanged()) { n, on -> n to on }
                .collect { runCatching { com.riyo.app.service.SealedLetterAlerts.schedule(this@RiyoApplication) } }
        }
        // Phase 5A: reminders you set reach you at their time.
        container.appScope.launch {
            container.repository.observeReminders().collect { r -> runCatching { com.riyo.app.service.ReminderAlerts.schedule(this@RiyoApplication, r.values) } }
        }
        container.appScope.launch {
            container.settings.settings.map { it.digestEnabled to it.digestHours }.distinctUntilChanged().collect { (on, hours) ->
                runCatching { com.riyo.app.service.Digest.schedule(this@RiyoApplication, on, hours) }
            }
        }
        // Data minimization: enforce the retention window every time the app process starts.
        container.appScope.launch {
            // 0.57.2 instrumentation: the previous process's exit (reason code and time only) goes to the liveness ring.
            runCatching { com.riyo.app.service.ProcessExits.recent(this@RiyoApplication, 1).firstOrNull()?.let { com.riyo.app.service.LivenessLog.previousExit(it) } }
            container.retention.run()
            // v0.1 → v0.2 upgrade: read events for notifications stored before events existed.
            container.repository.backfillEvents()
            // Behaviour: catch up on usage Android recorded since last time (does nothing if it's off).
            runCatching { container.behaviour.collect() }
            // Experiments: finish those whose days are over, and know which approved ones hold notifications.
            runCatching { container.change.refresh() }
            // Lio: look for possible real-life moments since last time (does nothing until the user turns Lio on).
            runCatching { container.lio.scan() }
            // Phase 2A: retention by source ceiling, then repair drift (Freeze §28.6), then queued work. Phase 1 never waits on it.
            if (container.storageProblem == null) runCatching {
                container.evidence.runRetention()
                container.evidence.reconcile()
                container.evidence.processDue()
                // 2C-1 (R2): a Mirror statement never outlives its evidence, even if the Mirror is never opened again.
                container.mirror.pruneAll()
            }
        }
    }
}

/** Avoids enabling the BuildConfig feature just for a version label. `BuildConfigInfoTest` fails when this drifts from app/build.gradle.kts. */
object BuildConfigInfo {
    const val VERSION = "0.64.3"
    const val VERSION_CODE = 131
}
