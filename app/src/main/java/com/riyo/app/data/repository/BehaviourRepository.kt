package com.riyo.app.data.repository

import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageAppDayEntity
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.domain.behaviour.AppUsage
import com.riyo.app.domain.behaviour.DailyAggregator
import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.ScreenPeriod
import com.riyo.app.domain.behaviour.SessionBuilder
import com.riyo.app.domain.behaviour.UsageSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/** Where usage events come from (Android's UsageStatsManager on a phone, a fake in tests). */
interface UsageSource {
    /** Usage access granted (special access in Android settings). */
    fun hasAccess(): Boolean
    fun events(from: Long, to: Long): List<RawUsageEvent>
    /** Packages that are not app use (home screen, System UI, Android). */
    fun excludedPackages(): Set<String> = SessionBuilder.SYSTEM_EXCLUDED
}

/** What a collection run found. */
enum class CollectResult { COLLECTED, DISABLED, NO_ACCESS, SKIPPED }

/**
 * Phase 3A measurement: Android usage events → app sessions → day summaries, stored locally.
 *
 * Reads only events Android already recorded, from a cursor, in one batch: no polling, no wake-ups.
 * Idempotent: re-reading from the cursor replaces what was stored from that point on. Package
 * names and timestamps only.
 */
class BehaviourRepository(
    private val db: RiyoDatabase,
    private val prefs: BehaviourPrefs,
    private val source: UsageSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.usage()
    private val lock = Mutex()
    @Volatile private var lastRun = 0L

    companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
        /** First run: read as far back as Android keeps events (about a week; OEM-dependent). */
        const val BACKFILL_MS = 7 * DAY_MS
        const val SESSIONS_KEPT_DAYS = 14L
        const val DAYS_KEPT = 180L
        const val DAYS_KEPT_WITHOUT_HISTORY = 2L
        /** From the notification listener: at most this often. */
        const val THROTTLE_MS = 30 * 60 * 1000L
        /**
         * Bump when the measurement rules change: stored sessions and days are rebuilt.
         * 2: a screen of an app stopping late no longer ends the app's session (real-device fix).
         * 3: screen-on periods are stored too (quick checks, returns, switching).
         */
        const val MEASUREMENT_VERSION = 3
        const val KIND_APP = "APP"
        const val KIND_UNLOCK = "UNLOCK"
        const val KIND_SCREEN = "SCREEN"
    }

    fun hasAccess(): Boolean = runCatching { source.hasAccess() }.getOrDefault(false)

    /** Throttled collection for background callers (the notification listener). */
    suspend fun collectIfDue(): CollectResult =
        if (clock() - lastRun < THROTTLE_MS) CollectResult.SKIPPED else collect()

    suspend fun collect(): CollectResult = lock.withLock {
        var settings = prefs.behaviour()
        if (!settings.enabled) return CollectResult.DISABLED
        if (!hasAccess()) return CollectResult.NO_ACCESS
        // Stored data built by older measurement rules is rebuilt from Android's records (as far back as
        // Android keeps them), so a corrected rule never leaves wrong numbers behind.
        if (settings.measurementVersion < 2) {
            dao.deleteAllSessions(); dao.deleteAllDays(); dao.deleteAllAppDays()
            prefs.resetProgress()
        } else if (settings.measurementVersion < 3 && settings.cursor != null) {
            // v3 only adds screen-on periods: read them back as far as Android keeps its records, up to
            // where measurement had got; app sessions and stored days are left exactly as they were.
            val until = settings.cursor
            val back = SessionBuilder.build(source.events(clock() - BACKFILL_MS, until), windowEnd = until, excluded = source.excludedPackages())
            dao.insertSessions(back.screens.filter { it.end <= until }.map { UsageSessionEntity(packageName = "", start = it.start, end = it.end, kind = KIND_SCREEN) })
        }
        if (settings.measurementVersion < MEASUREMENT_VERSION) {
            prefs.saveMeasurementVersion(MEASUREMENT_VERSION)
            settings = prefs.behaviour()
        }
        val now = clock()
        lastRun = now
        val zone = zone()
        val from = settings.cursor ?: (now - BACKFILL_MS)
        val events = source.events(from, now)
        val build = SessionBuilder.build(events, windowEnd = now, excluded = source.excludedPackages())

        // Measurement begins at the earliest event Android actually returned, never earlier.
        val firstMeasured = settings.firstMeasuredAt ?: build.firstEventAt

        dao.deleteSessionsFrom(from)
        dao.insertSessions(
            build.closed.map { UsageSessionEntity(packageName = it.packageName, start = it.start, end = it.end, kind = KIND_APP) } +
                build.unlocks.map { UsageSessionEntity(packageName = "", start = it, end = it, kind = KIND_UNLOCK) } +
                build.screens.map { UsageSessionEntity(packageName = "", start = it.start, end = it.end, kind = KIND_SCREEN) }
        )
        // Next time, start at the earliest app still open, so its whole session is read again once it ends.
        // Likewise for a screen that is still on.
        val cursor = listOfNotNull(build.open.minOfOrNull { it.start }, build.screenOnSince).minOrNull() ?: now
        prefs.saveProgress(cursor, firstMeasured, now)

        if (firstMeasured != null) {
            // Recompute every day touched by this run (from the old cursor's day to today).
            var day = DailyAggregator.dayOf(minOf(from, cursor), zone)
            val today = DailyAggregator.dayOf(now, zone)
            while (!day.isAfter(today)) {
                saveDay(day, zone, firstMeasured, now, build.open, settings.perAppDetail)
                day = day.plusDays(1)
            }
        }
        prune(now, zone, settings.keepHistory, settings.perAppDetail)
        CollectResult.COLLECTED
    }

    private suspend fun saveDay(day: LocalDate, zone: ZoneId, firstMeasured: Long, now: Long, open: List<UsageSession>, perApp: Boolean) {
        val from = DailyAggregator.dayStart(day, zone)
        val to = DailyAggregator.dayStart(day.plusDays(1), zone)
        val stored = dao.sessionsBetween(from, to)
        val sessions = stored.filter { it.kind == KIND_APP }.map { UsageSession(it.packageName, it.start, it.end) } +
            open.filter { it.end > from && it.start < to }                     // still in use: counted up to now
        val unlocks = stored.filter { it.kind == KIND_UNLOCK }.map { it.start }
        val d = DailyAggregator.aggregate(sessions, unlocks, day, zone, firstMeasured, now)
        if (d.measuredFrom >= to) return                                          // before measurement began: no row, no zeros
        val key = day.toString()
        dao.upsertDay(UsageDayEntity(key, d.screenTimeMs, d.sessions, d.unlocks, d.measuredFrom, d.complete, now))
        dao.deleteAppDays(key)
        if (perApp) dao.upsertAppDays(d.apps.map { UsageAppDayEntity(key, it.packageName, it.foregroundMs, it.sessions) })
    }

    private suspend fun prune(now: Long, zone: ZoneId, keepHistory: Boolean, perApp: Boolean) {
        dao.deleteSessionsBefore(now - SESSIONS_KEPT_DAYS * DAY_MS)
        val keep = if (keepHistory) DAYS_KEPT else DAYS_KEPT_WITHOUT_HISTORY
        val oldest = DailyAggregator.dayOf(now, zone).minusDays(keep - 1).toString()
        dao.deleteDaysBefore(oldest)
        dao.deleteAppDaysBefore(oldest)
        if (!perApp) dao.deleteAllAppDays()
    }

    /** Clear Behaviour history: every measured session and day, and where measurement had got to. */
    suspend fun clearHistory() = lock.withLock {
        dao.deleteAllSessions()
        dao.deleteAllDays()
        dao.deleteAllAppDays()
        prefs.resetProgress()
    }

    fun observeDays(limit: Int = 60): Flow<List<DayUsage>> = dao.observeDays(limit).map { rows ->
        rows.map { DayUsage(LocalDate.parse(it.day), it.screenTimeMs, it.sessions, it.unlocks, emptyList(), it.measuredFrom, it.complete) }
    }

    fun observeApps(day: LocalDate): Flow<List<AppUsage>> = dao.observeAppDays(day.toString()).map { rows ->
        rows.map { AppUsage(it.packageName, it.foregroundMs, it.sessions) }
    }

    /** Stored app sessions in [from, to) (for same-time-of-day comparisons). */
    suspend fun sessions(from: Long, to: Long): List<UsageSession> =
        dao.sessionsBetween(from, to).filter { it.kind == KIND_APP }.map { UsageSession(it.packageName, it.start, it.end) }

    suspend fun storedSessionCount(): Int = dao.sessionCount()

    /** Unlocks and screen-on periods in [from, to) (phone checks). */
    suspend fun checks(from: Long, to: Long): Pair<List<Long>, List<ScreenPeriod>> {
        val rows = dao.sessionsBetween(from, to)
        return rows.filter { it.kind == KIND_UNLOCK && it.start in from until to }.map { it.start } to
            rows.filter { it.kind == KIND_SCREEN }.map { ScreenPeriod(it.start, it.end) }
    }

    /** From when sessions are kept (older days have only their daily totals). */
    fun sessionsKeptFrom(today: LocalDate): LocalDate = today.minusDays(SESSIONS_KEPT_DAYS - 1)
}
