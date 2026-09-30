package com.riyo.app

import android.app.Application
import android.content.Context
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.NotificationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container. Small enough that Hilt would add more than it saves. */
class AppContainer(context: Context) {
    val database: RiyoDatabase = RiyoDatabase.create(context)
    val settings = SettingsRepository(context)
    val repository = NotificationRepository(database, settings)
    /** App-lifetime scope for fire-and-forget work that must outlive a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

class RiyoApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Data minimization: enforce the retention window every time the app process starts.
        container.appScope.launch {
            container.repository.pruneOld(container.settings.current().retentionDays)
            // v0.1 → v0.2 upgrade: read events for notifications stored before events existed.
            container.repository.backfillEvents()
        }
    }
}

/** Avoids enabling the BuildConfig feature just for a version label. Keep in sync with app/build.gradle.kts. */
object BuildConfigInfo {
    const val VERSION = "0.2.0"
}
