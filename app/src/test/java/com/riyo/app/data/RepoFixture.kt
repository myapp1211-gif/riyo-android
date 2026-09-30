package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.data.repository.toDomain
import java.time.ZoneId

/** A real repository on an in-memory Room database (Robolectric). Synthetic data only. */
class RepoFixture {
    val db: RiyoDatabase = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    /** The attention mode new notifications arrive in. */
    var mode: ModeContext = ModeContext.NORMAL
    val repo = NotificationRepository(
        db,
        settings = { RiyoSettings(processingEnabled = true, mode = mode) },
        processor = NotificationProcessor(extractor = RuleBasedEventExtractor(ZoneId.of("Asia/Kolkata"))),
    )
    private var n = 0

    suspend fun ingest(pkg: String, app: String, title: String, text: String, sender: String? = null): Long =
        repo.ingest(RawNotification("k${n++}", pkg, app, title, text, sender = sender, postedAt = System.currentTimeMillis() - n * 1000L))!!.id

    suspend fun get(id: Long): RiyoNotification = db.notifications().getById(id)!!.toDomain()
    suspend fun all(): List<RiyoNotification> = db.notifications().getSince(0).map { it.toDomain() }
    suspend fun rules() = db.rules().getAll()

    fun close() = db.close()
}
