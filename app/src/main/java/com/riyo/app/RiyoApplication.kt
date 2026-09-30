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
    /** App-lifetime scope for fire-and-forget work that must outlive a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
    const val VERSION = "0.12.0"
}
