package com.riyo.app.rt1

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.repository.EvidenceRepository
import com.riyo.app.evidence.CoverageInterval
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.RetentionClass
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * U1, S2a R2-F1 (owner U1-Q1 yes): coverage reads a complete day row only up to its `updatedAt`, so a later read in another
 * time zone may claim less coverage, never more.
 *
 * The row: UTC day D-10, cut at UTC midnights, complete, measured up to its own midnight (`updatedAt` = D-9 00:00 UTC), with
 * a lost gap after it. Read in a zone seven hours west of UTC (no daylight saving), that day ends at D-9 07:00 UTC: the seven
 * hours after D-9 00:00 UTC were never measured. Fixed instants; real Room (in memory) under Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class U1CoverageUpdatedAtTest {
    private val utc = ZoneId.of("UTC")
    private val west: ZoneId = ZoneOffset.ofHours(-7)
    private val today = LocalDate.of(2026, 9, 30)
    private fun day(n: Long) = today.minusDays(n)
    private fun at(d: LocalDate, h: Int, z: ZoneId = utc) = ZonedDateTime.of(d.atTime(h, 0), z).toInstant().toEpochMilli()
    private val now = at(today, 12)

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java)
        .allowMainThreadQueries().build()
    @After fun tearDown() = db.close()

    private suspend fun completeUtcDayMeasuredToItsMidnight() {
        EvidenceTriggers.install(db.openHelper.writableDatabase)
        db.usage().upsertDay(UsageDayEntity(day(10).toString(), 30 * 60_000L, 1, 0, measuredFrom = at(day(10), 0), complete = true,
            updatedAt = at(day(9), 0)))
    }

    private suspend fun fioCoverageReadIn(zone: ZoneId): List<CoverageInterval> {
        EvidenceRepository(db, retentionDays = { 7 }, dioPermitted = { true }, fioPermitted = { true }, zone = { zone }).reconcile(now)
        return db.evidence().coverage(Domain.FIO.name).map {
            CoverageInterval(Domain.FIO, it.source, it.start, it.end, CoverageState.valueOf(it.state), it.reason, RetentionClass.USAGE_SESSIONS)
        }
    }

    @Test fun aCompleteRowReadInAZoneWhereItsDayEndsLaterIsCoveredOnlyUpToItsUpdatedAt() = runBlocking {
        completeUtcDayMeasuredToItsMidnight()
        val coverage = fioCoverageReadIn(west)
        val past = CoverageRules.stateOver(coverage, at(day(9), 0), at(day(9), 7))
        assertTrue("D-9 00:00 to 07:00 UTC was never measured: it must not read COVERED; it read $past", past != CoverageState.COVERED)
        assertEquals("up to updatedAt the row still counts", CoverageState.COVERED,
            CoverageRules.stateOver(coverage, at(day(10), 0, west), at(day(9), 0)))
    }

    @Test fun inTheZoneItWasCutInACompleteRowStillCoversItsWholeDay() = runBlocking {
        completeUtcDayMeasuredToItsMidnight()
        assertEquals("the same zone: nothing changes", CoverageState.COVERED,
            CoverageRules.stateOver(fioCoverageReadIn(utc), at(day(10), 0), at(day(9), 0)))
    }
}
