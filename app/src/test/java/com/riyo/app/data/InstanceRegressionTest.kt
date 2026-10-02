package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.toDomain
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.RelevanceModel
import com.riyo.app.domain.model.InstanceEnd
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** Contract v4 Decisions 3 and 4 against the real repository: regressions 10–14. Synthetic notifications only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstanceRegressionTest {
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private val now = System.currentTimeMillis()
    private val zone = ZoneId.of("Asia/Kolkata")

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true) })
    }
    @After fun tearDown() = db.close()

    private suspend fun uber(key: String, title: String, minutesAgo: Long) =
        repo.ingest(RawNotification(key, "com.ubercab", "Uber", title, "", postedAt = now - minutesAgo * 60_000L))!!.id
    private suspend fun row(id: Long) = db.notifications().getById(id)!!.toDomain()
    private suspend fun all() = db.notifications().getSince(0).map { it.toDomain() }

    @Test fun regression13_meaningfulTransitionCreatesANewInstance() = runBlocking {
        val assigned = uber("u1", "Your driver has been assigned", 30)
        val arriving = uber("u2", "Your driver is 2 minutes away", 3)
        assertEquals("arriving is time-critical: a new instance", arriving, row(arriving).instanceId)
        assertEquals("the old one ends as Superseded", InstanceEnd.SUPERSEDED, row(assigned).instanceEnd)
    }

    @Test fun regression14_sameStageUpdateUpdatesInPlace() = runBlocking {
        val first = uber("u1", "Your driver is 4 minutes away", 5)
        val tick = uber("u2", "Your driver is 2 minutes away", 3)
        assertEquals("an ETA tick joins the same instance", first, row(tick).instanceId)
        assertNull("and ends nothing", row(first).instanceEnd)
    }

    @Test fun regression12_eventCompletionRemovesNow() = runBlocking {
        val arriving = uber("u1", "Your driver is 2 minutes away", 20)
        assertTrue(AttentionPlanner.plan(all(), now, zone)[AttentionBucket.NOW].orEmpty().any { it.id == arriving })
        val done = uber("u2", "Trip completed. ₹200.", 1)
        assertEquals(InstanceEnd.EVENT_SETTLED, row(arriving).instanceEnd)
        assertEquals("COMPLETED is History only", InstanceEnd.EVENT_SETTLED, row(done).instanceEnd)
        assertTrue(AttentionPlanner.plan(all(), now, zone)[AttentionBucket.NOW].orEmpty().isEmpty())
    }

    @Test fun regression11_promotionalCreatesNoEvent() = runBlocking {
        val promo = row(uber("u1", "20% off your next ride", 5))
        assertTrue(promo.reasonCodes.toString(), Reason.PROMOTIONAL in promo.reasonCodes)
        assertNull("no event", promo.event)
        assertNull("no instance", promo.instanceId)
        assertFalse("never escalates", promo.needsAttention)
    }

    @Test fun aNewDistinctAskStartsANewInstance_aRepeatDoesNot() = runBlocking {
        fun mom(key: String, text: String, min: Long) = RawNotification(key, "com.whatsapp", "WhatsApp", "Mom", text, sender = "Mom",
            androidCategory = "msg", postedAt = now - min * 60_000L, messageAt = now - min * 60_000L)
        val hello = repo.ingest(mom("c", "Reached home safely", 10))!!.id
        val ask = repo.ingest(mom("c", "Can you send me the photos?", 8))!!.id
        val again = repo.ingest(mom("c", "Please send the photos", 6))!!.id
        assertEquals(ask, row(ask).instanceId)
        assertEquals(InstanceEnd.SUPERSEDED, row(hello).instanceEnd)
        assertEquals("the same request again updates in place", ask, row(again).instanceId)
    }

    @Test fun aNewerCodeSupersedesTheOlder() = runBlocking {
        fun otp(key: String, code: String, min: Long) = RawNotification(key, "com.synthetic.bank", "Bank", "OTP", "$code is your OTP. Valid for 10 mins.", postedAt = now - min * 60_000L)
        val old = repo.ingest(otp("o1", "482913", 4))!!.id
        val fresh = repo.ingest(otp("o2", "771204", 1))!!.id
        assertEquals(InstanceEnd.SUPERSEDED, row(old).instanceEnd)
        assertEquals(fresh, row(fresh).instanceId)
    }

    /** Regression 10 (Contract v4 Decision 3): absence of a reaction is not evidence. */
    @Test fun regression10_noUntouchedPenalty() {
        val untouched = Fixtures.note(minutesAgo = 5 * 24 * 60)
        assertNull(RelevanceModel.signal(untouched, Fixtures.now))
        assertTrue(RelevanceModel.learn(List(20) { untouched }, Fixtures.now).isEmpty())
    }
}
