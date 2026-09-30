package com.riyo.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.domain.behaviour.BehaviourMetrics
import com.riyo.app.domain.behaviour.DailyAggregator
import com.riyo.app.domain.behaviour.DayDetail
import com.riyo.app.domain.behaviour.DayType
import com.riyo.app.domain.behaviour.Patterns
import com.riyo.app.domain.behaviour.ScreenPeriod
import com.riyo.app.domain.behaviour.UsageSession
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * Opt-in (-PriyoRealDb=<pulled riyo.db>): the Phase 3A V2 metrics over a COPY of a real phone
 * database, printed as **counts only** (no package names, no content), to compare with
 * `adb shell dumpsys usagestats`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RealDeviceBehaviourTest {
    @Test fun behaviourMetricsOnRealData() = runBlocking {
        val path = System.getProperty("riyo.realDb").orEmpty()
        org.junit.Assume.assumeTrue("set -PriyoRealDb=<path to pulled riyo.db> to run", path.isNotBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val target = context.getDatabasePath("real-behaviour.db").apply { parentFile?.mkdirs() }
        listOf("", "-wal", "-shm").forEach { s ->
            java.io.File(path + s).takeIf { it.exists() }?.copyTo(java.io.File(target.path + s), overwrite = true)
        }
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, target.name)
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val zone = ZoneId.of(System.getProperty("riyo.zone") ?: "Asia/Kolkata")
            val rows = room.usage().sessionsBetween(0, Long.MAX_VALUE)
            val apps = rows.filter { it.kind == BehaviourRepository.KIND_APP }.map { UsageSession(it.packageName, it.start, it.end) }
            val unlocks = rows.filter { it.kind == BehaviourRepository.KIND_UNLOCK }.map { it.start }
            val screens = rows.filter { it.kind == BehaviourRepository.KIND_SCREEN }.map { ScreenPeriod(it.start, it.end) }
            val days = room.usage().getDays()
            val today = LocalDate.parse(days.first().day)
            val from = DailyAggregator.dayStart(today, zone)
            val to = DailyAggregator.dayStart(today.plusDays(1), zone)
            val checks = BehaviourMetrics.checks(unlocks, screens, from, to)
            val sw = BehaviourMetrics.switching(apps, screens, from, to)
            val parts = BehaviourMetrics.parts(BehaviourMetrics.rhythm(apps, unlocks, today, zone))
            val screenDays = screens.map { DailyAggregator.dayOf(it.start, zone) }.toSet().sorted()
            println("Real device behaviour: today=$today storedDays=${days.size} appSessions=${apps.count { it.start in from until to }} " +
                "unlocks=${checks?.unlocks} screenOns=${screens.count { it.start in from until to }} quick=${checks?.quick} " +
                "returned5=${checks?.returnedSoon} switches=${sw?.switches} longestMin=${sw?.longest?.durationMs?.div(60_000)} " +
                "parts=${parts.associate { it.part.name to it.screenMs / 60_000 }} screenDays=$screenDays")
            val complete = days.filter { it.complete && it.day < today.toString() }.map { d ->
                val day = LocalDate.parse(d.day)
                val a = DailyAggregator.dayStart(day, zone); val b = DailyAggregator.dayStart(day.plusDays(1), zone)
                DayDetail(day, apps.filter { it.start in a until b }, unlocks.filter { it in a until b })
            }
            println("Real device patterns: ${Patterns.detect(complete, DayType.of(today), zone).let { r ->
                when (r) {
                    is com.riyo.app.domain.behaviour.PatternResult.NotEnoughData -> "not enough data (${r.have} of ${r.need} ${r.type.plural})"
                    is com.riyo.app.domain.behaviour.PatternResult.Found -> "${r.patterns.size} found over ${r.daysConsidered} days: " +
                        r.patterns.joinToString { "${it.startHour}-${it.endHour}h seen ${it.daysSeen}/${it.daysConsidered} typical ${it.typicalUnlocks} unlocks" }
                }
            }}")
        } finally {
            room.close()
        }
    }
}
