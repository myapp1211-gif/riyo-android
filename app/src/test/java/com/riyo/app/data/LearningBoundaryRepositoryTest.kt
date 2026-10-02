package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** B3, B4 (docs/RIYO_BEHAVIOUR_LEARNING_TEST_PLAN.md): outside the boundary, nothing is learned; forgetting is real. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LearningBoundaryRepositoryTest {
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private val now = System.currentTimeMillis()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true) })
    }
    @After fun tearDown() = db.close()

    @Test fun b3_anIntimateMessageIsStoredAndShown_butTeachesNothing() = runBlocking {
        val id = repo.ingest(RawNotification("k1", "com.whatsapp", "WhatsApp", "Sam", "send nudes", sender = "Sam", postedAt = now - 1_000L))!!.id
        assertTrue("still received like any notification", repo.get(id) != null)
        repo.markOpened(id); repo.markHandled(id)
        assertTrue("no pattern about Sam", db.behavior().getAll().none { it.sender == "Sam" })
    }

    @Test fun b4_forgetAPerson_startsFromZero_onlyForThem() = runBlocking {
        listOf("Asha", "Ravi").forEach { who -> repeat(3) { repo.ingest(RawNotification("$who$it", "com.whatsapp", "WhatsApp", who, "hello $it", sender = who, postedAt = now - it * 1_000L)) } }
        assertEquals(3, db.behavior().get("com.whatsapp", "Asha")!!.posted)
        repo.forgetBehavior("com.whatsapp", "Asha")
        assertEquals(null, db.behavior().get("com.whatsapp", "Asha"))
        assertEquals(3, db.behavior().get("com.whatsapp", "Ravi")!!.posted)
    }
}
