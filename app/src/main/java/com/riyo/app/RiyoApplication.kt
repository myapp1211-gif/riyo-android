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

/** Manual dependency container. Small enough that Hilt would add more than it saves. */
class AppContainer(context: Context) {
    /** Optional at-rest encryption: converted (if you switched it) before the database opens. */
    val storage = DatabaseStorage(context)
    val database: RiyoDatabase = RiyoDatabase.create(context, storage.prepare())
    val settings = SettingsRepository(context)
    /** Optional contacts check; follows the "Recognise saved contacts" setting. */
    val contacts = AndroidContactLookup(context)
    val repository = NotificationRepository(database, settings, contacts = contacts)
    /** Phase 3A: Behaviour measurement (Android usage records → sessions → days), local only. */
    val behaviour = BehaviourRepository(database, settings, AndroidUsageSource(context))
    /** App names and declared categories (for Srio). */
    val apps: com.riyo.app.data.repository.AppInfoSource = com.riyo.app.data.repository.AndroidAppInfo(context)
    /** Phase 3C: goals and experiments the user chose (nothing here changes the phone by itself). */
    val change = com.riyo.app.data.repository.ChangeRepository(database, settings)
    /** Phase 5A: the content-free ledger (events and per-source days) that outlives retention. */
    val ledger = com.riyo.app.data.repository.LedgerRepository(database)
    /** Life Tree: daily aggregates, cached life states and recognition (all local). */
    val life = com.riyo.app.data.repository.LifeRepository(database, settings, behaviour, repository, change)
    /** App-lifetime scope for fire-and-forget work that must outlive a screen. */
    // Background upkeep (ledger, widget, alarms) must never crash the app: failures are logged and contained.
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        android.util.Log.w("Riyo", "Background task failed", e)
    })
}

class RiyoApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch { container.settings.settings.collect { container.contacts.enabled = it.useContacts } }
        // Phase 3B: from now on, mode periods are recorded (so focus time can be measured).
        container.appScope.launch { container.settings.startModeHistory() }
        // Phase 4F: keep the home-screen widget current (only when one exists), and keep the calm summary scheduled.
        container.appScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            container.repository.observeAll().debounce(1_500).collect { items ->
                runCatching { container.ledger.sync(items.filter { !it.isDemo }) }
                runCatching { com.riyo.app.service.RiyoWidget.refresh(this@RiyoApplication) }
            }
        }
        // Life Tree: the optional step counter follows the user's choice.
        container.appScope.launch {
            container.settings.settings.map { it.stepsEnabled }.distinctUntilChanged().collect { on ->
                runCatching { com.riyo.app.service.StepTracker.update(this@RiyoApplication, on) }
            }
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
            container.repository.pruneOld(container.settings.current().retentionDays)
            // v0.1 → v0.2 upgrade: read events for notifications stored before events existed.
            container.repository.backfillEvents()
            // Behaviour: catch up on usage Android recorded since last time (does nothing if it's off).
            runCatching { container.behaviour.collect() }
            // Experiments: finish those whose days are over, and know which approved ones hold notifications.
            runCatching { container.change.refresh() }
        }
    }
}

/** Avoids enabling the BuildConfig feature just for a version label. Keep in sync with app/build.gradle.kts. */
object BuildConfigInfo {
    const val VERSION = "0.18.0"
}
