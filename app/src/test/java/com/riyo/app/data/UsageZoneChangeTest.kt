package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.data.repository.UsageSource
import com.riyo.app.domain.behaviour.UsageKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Days are cut at local midnights. When the phone's time zone changes (travel, or the zone setting), the days whose
 * sessions are all still kept are re-cut at the new zone's midnights, so no measured minute is counted in two days and
 * none is lost. Riyo stores no time zone: the first collection of every process re-cuts (synthetic events, in-memory DB).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsageZoneChangeTest {
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val utc = ZoneId.of("UTC")
    private var zone: ZoneId = kolkata
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(d: LocalDate, h: Int, m: Int = 0, z: ZoneId = kolkata) = ZonedDateTime.of(d.atTime(h, m), z).toInstant().toEpochMilli()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries().build()
    @After fun tearDown() = db.close()

    private class Prefs(var s: BehaviourSettings = BehaviourSettings(enabled = true)) : BehaviourPrefs {
        override suspend fun behaviour() = s
        override suspend fun saveProgress(cursor: Long, firstMeasuredAt: Long?, lastCollectedAt: Long) {
            s = s.copy(cursor = cursor, firstMeasuredAt = firstMeasuredAt, lastCollectedAt = lastCollectedAt)
        }
        override suspend fun resetProgress() { s = s.copy(cursor = null, firstMeasuredAt = null, lastCollectedAt = null) }
        override suspend fun saveMeasurementVersion(v: Int) { s = s.copy(measurementVersion = v) }
    }

    private class Source(val events: MutableList<RawUsageEvent> = mutableListOf()) : UsageSource {
        override fun hasAccess() = true
        override fun events(from: Long, to: Long): List<RawUsageEvent> = events.filter { it.ts in from until to }
    }

    private val prefs = Prefs()
    private val source = Source()
    private var now = at(today, 21)
    /** A new repository is what a new app process gets (it knows nothing in memory). */
    private fun process() = BehaviourRepository(db, prefs, source, zone = { zone }, clock = { now })
    private var repo = process()

    /** App sessions as instants; the same list is what the days must add up to. */
    private val sessions = mutableListOf<Pair<Long, Long>>()
    private fun use(pkg: String, start: Long, end: Long) {
        source.events += RawUsageEvent(start, pkg, UsageKind.RESUMED, "Main")
        source.events += RawUsageEvent(end, pkg, UsageKind.PAUSED, "Main")
        sessions += start to end
    }

    /** Time of [sessions] inside [day] cut at [z]'s midnights. */
    private fun expected(day: LocalDate, z: ZoneId): Long {
        val from = day.atStartOfDay(z).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        return sessions.sumOf { (s, e) -> (minOf(e, to) - maxOf(s, from)).coerceAtLeast(0) }
    }

    private fun usage() {
        // Measurement reaches back to two days ago; sessions sit near Kolkata midnight, where the two zones disagree.
        source.events += RawUsageEvent(at(today.minusDays(2), 0, 1), "", UsageKind.UNLOCK)
        use("wa", at(today.minusDays(2), 9), at(today.minusDays(2), 9, 40))
        use("yt", at(today.minusDays(2), 23, 30), at(today.minusDays(1), 0, 30))        // across Kolkata midnight
        use("wa", at(today.minusDays(1), 2), at(today.minusDays(1), 3))                  // still the day before in UTC
        use("yt", at(today.minusDays(1), 20), at(today.minusDays(1), 20, 50))
        use("wa", at(today, 1), at(today, 1, 45))                                        // yesterday in UTC
        use("yt", at(today, 10), at(today, 10, 20))
    }

    private suspend fun days() = repo.observeDays().first().associate { it.day to it.screenTimeMs }

    @Test fun reCuttingInTheSameZoneChangesNothing() = runBlocking {
        usage()
        repo.collect()
        val first = days()
        first.forEach { (d, ms) -> assertEquals("$d cut at Kolkata midnights", expected(d, kolkata), ms) }
        repo = process()                  // a restart: the first collection re-cuts
        now += 3_600_000
        repo.collect()
        assertEquals("same zone, same days", first, days())
    }

    @Test fun aZoneChangeWhileRunningReCutsTheKeptDays_noMinuteTwiceNoneLost() = runBlocking {
        usage()
        repo.collect()
        val total = sessions.sumOf { it.second - it.first }
        assertEquals("before: every minute in exactly one day", total, days().values.sum())

        zone = utc                       // the phone moved to UTC
        now += 3_600_000
        repo.collect()

        val after = days()
        after.forEach { (d, ms) -> assertEquals("$d re-cut at UTC midnights", expected(d, utc), ms) }
        assertEquals("after: still every minute in exactly one day", total, after.values.sum())
    }

    @Test fun aZoneChangeWhileRiyoWasNotRunningIsCaughtByTheNextProcess() = runBlocking {
        usage()
        repo.collect()
        zone = utc
        repo = process()
        now += 3_600_000
        repo.collect()
        days().forEach { (d, ms) -> assertEquals("$d re-cut at UTC midnights", expected(d, utc), ms) }
        assertEquals(sessions.sumOf { it.second - it.first }, days().values.sum())
    }

    @Test fun reCuttingNeverInventsDaysBeforeMeasurementBegan() = runBlocking {
        usage()
        repo.collect()
        zone = utc
        repo = process()
        now += 3_600_000
        repo.collect()
        // Measurement began at 00:01 Kolkata two days ago, which is the evening before in UTC: that partial day is measured
        // (a true zero until the first session); no day before it gets a row.
        val began = java.time.Instant.ofEpochMilli(at(today.minusDays(2), 0, 1)).atZone(utc).toLocalDate()
        assertEquals("the first stored day is the day measurement began", began, days().keys.minOrNull())
    }
}
