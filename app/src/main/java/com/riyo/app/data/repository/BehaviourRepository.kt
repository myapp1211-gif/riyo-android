package com.riyo.app.data.repository

import com.riyo.app.data.local.BehaviourDayEntity
import com.riyo.app.data.local.CoverageTransitionEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageAppDayEntity
import com.riyo.app.data.local.UsageDao
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.BehaviourPrefs
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.domain.behaviour.AppUsage
import com.riyo.app.domain.behaviour.BehaviourThresholds
import com.riyo.app.domain.behaviour.DailyAggregator
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.behaviour.ModeHistory
import com.riyo.app.domain.behaviour.NotificationMark
import com.riyo.app.domain.behaviour.RawUsageEvent
import com.riyo.app.domain.behaviour.Rollups
import com.riyo.app.domain.behaviour.ScreenPeriod
import com.riyo.app.domain.behaviour.SessionBuilder
import com.riyo.app.domain.behaviour.UsageSession
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.Domain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong

/** Where usage events come from (Android's UsageStatsManager on a phone, a fake in tests). */
interface UsageSource {
    /** Usage access granted (special access in Android settings). */
    fun hasAccess(): Boolean
    /**
     * Android's usage events in [from, to). An empty list means "Android answered and there was nothing". If the platform
     * cannot answer at all (no usage service, no result, access refused) this throws [UsageSourceUnavailable]: a failed
     * read must never look like a quiet period.
     */
    @Throws(UsageSourceUnavailable::class)
    fun events(from: Long, to: Long): List<RawUsageEvent>
    /** Packages that are not app use (home screen, System UI, Android). */
    fun excludedPackages(): Set<String> = SessionBuilder.SYSTEM_EXCLUDED
}

/** The platform could not supply usage events (which is not the same as "there were none"). Carries no usage data. */
class UsageSourceUnavailable(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * What a collection run found. [FAILED]: the platform could not be read; nothing was written and the cursor did not move.
 * [NO_ACCESS]: Usage access is off (checked directly with Android); nothing was read or written and the cursor did not move.
 */
enum class CollectResult { COLLECTED, DISABLED, NO_ACCESS, SKIPPED, FAILED }

/**
 * Phase 3A/3B measurement: Android usage events → app sessions → day summaries → daily behaviour
 * rollups, stored locally.
 *
 * Reads only events Android already recorded, from a cursor, in one batch: no polling, no wake-ups.
 * Idempotent: re-reading from the cursor replaces what was stored from that point on. Package
 * names and timestamps only; notifications are read as (app, thread, time), never their content.
 */
class BehaviourRepository(
    private val db: RiyoDatabase,
    private val prefs: BehaviourPrefs,
    private val source: UsageSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val thresholds: BehaviourThresholds = BehaviourThresholds(),
) {
    private val dao = db.usage()
    private val lock = Mutex()
    @Volatile private var lastRun = 0L
    /**
     * The zone this process last cut days in. Kept in memory only: Riyo stores no time zone (it would say roughly where
     * you are). Unknown after a restart, so the first collection of a process re-cuts the kept days; in the same zone that
     * gives the same days, and after a change (travel, or the zone setting) no hour is counted in two days.
     */
    @Volatile private var cutZone: ZoneId? = null
    /**
     * U1-Q2 (S2b F-5): an off stretch with no recorded switch-on, and where this process took it to end (the switch-off's
     * recorded time to the first collection that found Usage access back). Kept in memory only, like [cutZone]: nothing is
     * stored. Unknown after a restart, which then ends the stretch no earlier (see [regrantClosedAt]). U1 round 2 (F-A): set
     * only by a collection that ends COLLECTED, and forgotten whenever a collection finds Usage access off, so a later
     * switch-off that the record never got (it holds no second "off" row) is never taken as still switched back on.
     * U1 round 3 (F-R2-1): also forgotten whenever [hasAccess] answers off, from any caller (the Usage-access watcher, the
     * UI, SeenWatch), and kept by a collection only if no such answer came during it ([accessOffSeen]).
     */
    @Volatile private var regrantSeen: Pair<Long, Long>? = null
    /**
     * U1 round 3 (F-R2-1): how many times [hasAccess] has answered off in this process. In memory only, nothing is stored. A
     * collection notes it before its first access check and keeps its re-grant end only if it has not moved since.
     */
    private val accessOffSeen = AtomicLong()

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
         * 4: daily behaviour rollups (Phase 3B), built for every day whose sessions are still kept.
         * 5: rollups also count notifications opened from the shade (exact taps, Phase 3C).
         */
        const val MEASUREMENT_VERSION = 5
        const val KIND_APP = "APP"
        const val KIND_UNLOCK = "UNLOCK"
        const val KIND_SCREEN = "SCREEN"

        /**
         * Contract v4 Decision 5, usage rows by time: sessions [SESSIONS_KEPT_DAYS] days; days, app-days and behaviour
         * days [DAYS_KEPT] days ([DAYS_KEPT_WITHOUT_HISTORY] with history off); no app-days with per-app detail off.
         * The one rule, used after every collection and by the app-wide [Retention.run], so old rows go even while
         * measurement is off or Usage access is revoked.
         */
        suspend fun pruneByTime(dao: UsageDao, now: Long, zone: ZoneId, keepHistory: Boolean, perApp: Boolean) {
            dao.deleteSessionsBefore(now - SESSIONS_KEPT_DAYS * DAY_MS)
            val keep = if (keepHistory) DAYS_KEPT else DAYS_KEPT_WITHOUT_HISTORY
            val oldest = DailyAggregator.dayOf(now, zone).minusDays(keep - 1).toString()
            dao.deleteDaysBefore(oldest)
            dao.deleteAppDaysBefore(oldest)
            dao.deleteBehaviourDaysBefore(oldest)
            if (!perApp) dao.deleteAllAppDays()
        }
    }

    /**
     * Usage access, asked of Android directly (false if Android can't say). U1 round 3 (F-R2-1): an "off" answer, to any
     * caller, ends any remembered re-grant: the counter moves first, then the end is cleared, so a collection that checks
     * the counter after writing its end (see [keepRegrant]) never leaves an end standing after an "off" answer.
     */
    fun hasAccess(): Boolean {
        val on = runCatching { source.hasAccess() }.getOrDefault(false)
        if (!on) {
            accessOffSeen.incrementAndGet()
            regrantSeen = null
        }
        return on
    }

    /**
     * An app (not the home screen or System UI) went to the background in [from, to): the moment a visit can have ended.
     * Read only, nothing stored, a window of seconds (the fast seen-check's probe). If Android can't say, true: the
     * caller then does the full check rather than miss anything.
     */
    fun appLeftBetween(from: Long, to: Long): Boolean = runCatching {
        val excluded = source.excludedPackages()
        source.events(from, to).any {
            (it.kind == com.riyo.app.domain.behaviour.UsageKind.PAUSED || it.kind == com.riyo.app.domain.behaviour.UsageKind.STOPPED) &&
                it.packageName !in excluded
        }
    }.getOrDefault(true)

    /** Throttled collection for background callers (the notification listener). */
    suspend fun collectIfDue(minIntervalMs: Long = THROTTLE_MS): CollectResult =
        if (clock() - lastRun < minIntervalMs) CollectResult.SKIPPED else collect()

    suspend fun collect(): CollectResult = lock.withLock {
        var settings = prefs.behaviour()
        if (!settings.enabled) return CollectResult.DISABLED
        val offMark = accessOffSeen.get()                          // F-R2-1: noted before this run's first access check
        if (!hasAccess()) {
            regrantSeen = null                                     // F-A: access found off, so any remembered re-grant is over
            return CollectResult.NO_ACCESS
        }
        val before = settings.measurementVersion
        val now = clock()
        // GQ-21 a: what Android recorded while Usage access was off is never counted as measured. The only record of when it
        // was off is Riyo Core's coverage_transitions (written by the evidence layer at the times it sampled the permission;
        // only read here, never written), so these are the same stretches coverage reads as NOT_PERMITTED. U1-Q2 (S2b F-5):
        // if the newest row still says off, the switch-on is not recorded yet. Measurement does not wait for the record:
        // Usage access is checked directly, and if it is on, the off stretch is taken as closed at the first collection that
        // found access back and this run collects normally (no time limit). If it is off, nothing is read or written.
        // F-A: the end is remembered for later collections only once this run ends COLLECTED.
        val (closedSpans, openSince) = revokedSpans(db.evidence().transitions(Domain.FIO.name, CoverageRules.SOURCE_USAGE))
        val regrant: Pair<Long, Long>? = if (openSince == null) null else {
            val end = regrantClosedAt(openSince, now) ?: return CollectResult.NO_ACCESS
            if (end > openSince) openSince to end else null
        }
        val revoked = if (regrant == null) closedSpans else closedSpans + regrant
        lastRun = now
        val zone = zone()
        // Stored data built by older measurement rules is rebuilt from Android's records (as far back as
        // Android keeps them), so a corrected rule never leaves wrong numbers behind.
        val rebuild = before < 2
        val storedCursor = if (rebuild) null else settings.cursor
        val from = storedCursor ?: (now - BACKFILL_MS)
        // Android keeps its events for about a week. A cursor older than that ("a lost gap") may cover days Android can no
        // longer return: they are NOT MEASURED (no row, no zeros), never "no activity". The read still starts at the cursor,
        // so every event Android does still return is kept.
        val lostGap = storedCursor != null && storedCursor < now - BACKFILL_MS
        // Every platform read comes first: a read that fails (UsageSourceUnavailable) writes nothing and leaves the stored
        // data, the cursor and any rebuild exactly as they were, so the span stays unmeasured and the next read recovers it.
        val screensBack = if (before < 3 && storedCursor != null) {
            // v3 only adds screen-on periods: read them back as far as Android keeps its records, up to
            // where measurement had got; app sessions and stored days are left exactly as they were.
            val back = try {
                source.events(now - BACKFILL_MS, storedCursor)
            } catch (e: UsageSourceUnavailable) {
                if (!hasAccess()) regrantSeen = null               // F-A: the read failed with access found off (F-2)
                return CollectResult.FAILED
            }
            SessionBuilder.build(back, windowEnd = storedCursor, excluded = source.excludedPackages()).screens.filter { it.end <= storedCursor }
                .screensOutside(revoked)
        } else null
        val events = try {
            source.events(from, now)
        } catch (e: UsageSourceUnavailable) {
            if (!hasAccess()) regrantSeen = null                   // F-A: the read failed with access found off (F-2)
            return CollectResult.FAILED
        }
        val build = SessionBuilder.build(events, windowEnd = now, excluded = source.excludedPackages())
        // After a lost gap, measurement is claimed again only from the earliest event Android actually returned in this read.
        // If it returned nothing at all, nothing is measured yet: nothing is written (no session, day, rollup, screen back-fill
        // or measurement-version change, so an upgrade still runs in full on a later read) and the cursor stays where it was.
        val resumedAt = if (lostGap) build.firstEventAt else null
        if (lostGap && resumedAt == null) {
            prune(now, zone, settings.keepHistory, settings.perAppDetail)
            keepRegrant(regrant, offMark)                           // F-A, F-R2-1: this run ends COLLECTED
            return CollectResult.COLLECTED
        }
        if (rebuild) {
            dao.deleteAllSessions(); dao.deleteAllDays(); dao.deleteAllAppDays(); dao.deleteAllBehaviourDays()
            prefs.resetProgress()
        }
        screensBack?.let { back -> dao.insertSessions(back.map { UsageSessionEntity(packageName = "", start = it.start, end = it.end, kind = KIND_SCREEN) }) }
        if (before < MEASUREMENT_VERSION) {
            prefs.saveMeasurementVersion(MEASUREMENT_VERSION)
            settings = prefs.behaviour()
        }
        // The stored days may have been cut at another zone's midnights: re-cut every day whose sessions are all still
        // kept, so no hour is counted in two days and none is lost. Older days keep only their totals.
        val recut = cutZone != zone

        // Measurement begins at the earliest event Android actually returned, never earlier (GQ-21 a: and never while Usage
        // access was recorded off, so an earliest event inside such a stretch moves to where access was recorded back).
        val firstMeasured = settings.firstMeasuredAt ?: build.firstEventAt?.let { t -> revoked.fold(t) { acc, (a, b) -> if (acc >= a && acc < b) b else acc } }
        // GQ-21 a: nothing inside a revoked stretch is kept: sessions and screen-on periods crossing its edges are cut at them,
        // unlocks inside it are dropped. With no revoked stretch these are the lists the builder returned.
        val closed = build.closed.sessionsOutside(revoked)
        val open = build.open.sessionsOutside(revoked)
        val unlocks = if (revoked.isEmpty()) build.unlocks else build.unlocks.filterNot { t -> revoked.any { t >= it.first && t < it.second } }
        val screens = build.screens.screensOutside(revoked)

        dao.deleteSessionsFrom(resumedAt ?: from)                 // after a lost gap, never delete what Android no longer returns
        dao.insertSessions(
            closed.map { UsageSessionEntity(packageName = it.packageName, start = it.start, end = it.end, kind = KIND_APP) } +
                unlocks.map { UsageSessionEntity(packageName = "", start = it, end = it, kind = KIND_UNLOCK) } +
                screens.map { UsageSessionEntity(packageName = "", start = it.start, end = it.end, kind = KIND_SCREEN) }
        )
        // Next time, start at the earliest app still open, so its whole session is read again once it ends.
        // Likewise for a screen that is still on.
        val cursor = listOfNotNull(build.open.minOfOrNull { it.start }, build.screenOnSince).minOrNull() ?: now
        prefs.saveProgress(cursor, firstMeasured, now)

        if (firstMeasured != null) {
            val modes = prefs.modeHistory(now)
            // Recompute every day touched by this run (from the old cursor's day to today); after an
            // upgrade to rollups, every day whose sessions are still kept.
            val today = DailyAggregator.dayOf(now, zone)
            var day = DailyAggregator.dayOf(minOf(from, cursor), zone)
            if (before in 2 until MEASUREMENT_VERSION) day = minOf(day, today.minusDays(SESSIONS_KEPT_DAYS - 1))
            if (recut) day = minOf(day, firstFullyKeptDay(now, zone))
            // Where measurement is known to have run, as instants (so it holds whatever zone the stored days were cut in):
            // each stored day row from where it was measured to how far it was measured (measuredFrom to updatedAt), and
            // what this run read (from the cursor or, after a lost gap, from where Android's records resume). Never before
            // measurement began, never past now. A stretch nobody measured (a lost gap) is in none of them, so no day,
            // whatever its zone, can be claimed over it. GQ-21 a: a stretch with Usage access recorded off is cut out of them
            // the same way, so a day wholly inside one gets no row and a day partly inside one is never complete.
            val storedDays = dao.getDays()
            val measured = measuredStretches(
                storedDays.map { it.measuredFrom to it.updatedAt } + ((resumedAt ?: from) to now), floor = firstMeasured, ceiling = now,
            ).flatMap { (s, e) -> outside(s, e, revoked) }
            // Q-R2-1: the rows as they were before this run (a day's row is written only by that day's own save below), and
            // where this run's re-cut begins, so a row cut at another zone's midnights is never counted in two days.
            val storedByDay = storedDays.associateBy { it.day }
            val claimFrom = DailyAggregator.dayStart(day, zone)
            while (!day.isAfter(today)) {
                saveDay(day, zone, measured, open, settings, modes, storedByDay[day.toString()], claimFrom)
                day = day.plusDays(1)
            }
        }
        cutZone = zone
        prune(now, zone, settings.keepHistory, settings.perAppDetail)
        keepRegrant(regrant, offMark)                               // F-A, F-R2-1: this run ends COLLECTED
        CollectResult.COLLECTED
    }

    /**
     * F-A, F-R2-1: at the end of a COLLECTED run, remember [regrant] for later collections only if no [hasAccess] call (from
     * this run or any other thread) answered off since [offMark]. The end is written first and the counter read after: an
     * "off" answer moves the counter before it clears the end, so either this read sees the counter moved, or that clear
     * comes after this write. Both ways no end is left standing after an "off" answer.
     */
    private fun keepRegrant(regrant: Pair<Long, Long>?, offMark: Long) {
        regrantSeen = regrant
        if (accessOffSeen.get() != offMark) regrantSeen = null
    }

    /** Rebuild the rollups of every day whose sessions are kept (e.g. after notification analysis is switched). */
    suspend fun rebuildRollups() = lock.withLock {
        val settings = prefs.behaviour()
        if (settings.firstMeasuredAt == null || !settings.enabled) return@withLock
        val now = clock()
        val zone = zone()
        val today = DailyAggregator.dayOf(now, zone)
        val modes = prefs.modeHistory(now)
        val stored = dao.getDays().map { it.day }.toSet()
        var day = today.minusDays(SESSIONS_KEPT_DAYS - 1)
        while (!day.isAfter(today)) {
            if (day.toString() in stored) saveRollup(day, zone, emptyList(), settings, modes)
            day = day.plusDays(1)
        }
    }

    /**
     * The union of [stretches] (start to end instants), cut to [floor, ceiling]: sorted pieces that neither overlap nor touch.
     */
    private fun measuredStretches(stretches: List<Pair<Long, Long>>, floor: Long, ceiling: Long): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        for ((s, e) in stretches.map { maxOf(it.first, floor) to minOf(it.second, ceiling) }.filter { it.second > it.first }.sortedBy { it.first }) {
            val last = out.lastOrNull()
            if (last != null && s <= last.second) out[out.size - 1] = last.first to maxOf(last.second, e) else out += s to e
        }
        return out
    }

    /**
     * GQ-21 a: the closed stretches with Usage access recorded off, from an "off" row to the next "on" row at the times they
     * were sampled (as coverage reads them, CoverageRules.fio), sorted and apart; and, while the newest row still says off,
     * when that open stretch began (else null).
     */
    private fun revokedSpans(rows: List<CoverageTransitionEntity>): Pair<List<Pair<Long, Long>>, Long?> {
        val out = ArrayList<Pair<Long, Long>>()
        var offSince: Long? = null
        for (t in rows.sortedBy { it.at }) {
            val since = offSince
            if (!t.permitted && since == null) offSince = t.at
            else if (t.permitted && since != null) { if (t.at > since) out += since to t.at; offSince = null }
        }
        return out to offSince
    }

    /**
     * U1-Q2 (S2b F-5): where an off stretch that began at [offAt] and has no recorded switch-on ends; null while Usage access
     * is off. It ends at the first collection that found access back and ended COLLECTED, and stays there for this process
     * ([regrantSeen], which only a COLLECTED run sets), so every later collection measures after it without waiting for the
     * evidence layer. Access is checked again here, after the record was read, so the "off" row was already written when
     * access was found on: a switch-off recorded while this collection was starting can never be taken as switched back on.
     * In a new process the first such collection is not known, so the stretch ends at this one: later, never earlier, so a
     * restart claims less, never more. Once the switch-on is recorded, the record's time is used instead (a closed stretch).
     */
    private fun regrantClosedAt(offAt: Long, now: Long): Long? {
        val seen = regrantSeen
        if (seen != null && seen.first == offAt) return seen.second
        if (!hasAccess()) {
            regrantSeen = null                                     // F-A: access found off
            return null
        }
        val end = maxOf(clock(), now)
        return if (end <= offAt) offAt else end            // end <= offAt: nothing after the switch-off is read yet
    }

    /**
     * Q-R2-1: [row] is stored under a day this run claims nothing for ([from] to [to] in this zone). It was cut at another
     * zone's midnights, and its time is counted in this zone's other days, when what it says it measured ([measuredFrom] to
     * [updatedAt]) lies wholly outside this day here, and partly inside a piece this run claims from the first day it
     * re-cuts ([claimFrom]) on. A row cut at this zone's midnights always reaches into its own day, so it never matches;
     * neither does a row whose time is only cut out by a revoked stretch or by where measurement began (it still reaches
     * into its own day, and stays as it is).
     */
    private fun cutInAnotherZone(row: UsageDayEntity, from: Long, to: Long, measured: List<Pair<Long, Long>>, claimFrom: Long): Boolean =
        (row.measuredFrom >= to || row.updatedAt <= from) &&
            measured.any { (s, e) -> maxOf(s, row.measuredFrom, claimFrom) < minOf(e, row.updatedAt) }

    /**
     * Q-R2-1, U1 round 2 (F-B, OQ-1 keep): every minute [row] counts is backed by app use this same run re-saves. That use
     * is the stored app sessions, plus this run's still-open ones, inside what the row says it measured ([measuredFrom] to
     * [updatedAt]) and inside the pieces this run claims from [claimFrom] on (every day such a piece reaches is re-saved from
     * them). Only then does removing the row lose nothing. Otherwise (for example an app still open at the last collection
     * before a lost gap, which was never stored, or sessions pruned after 14 days) the row is kept, with a possible double
     * count, because its minutes exist nowhere else.
     */
    private suspend fun backedByWhatThisRunSaves(row: UsageDayEntity, measured: List<Pair<Long, Long>>, claimFrom: Long, open: List<UsageSession>): Boolean {
        val windows = measured.mapNotNull { (s, e) -> (maxOf(s, row.measuredFrom, claimFrom) to minOf(e, row.updatedAt)).takeIf { it.second > it.first } }
        if (windows.isEmpty()) return false
        val use = dao.sessionsBetween(windows.first().first, windows.last().second).filter { it.kind == KIND_APP }.map { it.start to it.end } +
            open.map { it.start to it.end }
        val backed = DailyAggregator.unionMs(windows.flatMap { (a, b) -> use.mapNotNull { (s, e) -> (maxOf(s, a) to minOf(e, b)).takeIf { it.second > it.first } } })
        return backed >= row.screenTimeMs
    }

    /** [start, end) without the [spans]: the pieces outside them, in order (the whole stretch when none touches it). */
    private fun outside(start: Long, end: Long, spans: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
        var pieces = listOf(start to end)
        for ((a, b) in spans) pieces = pieces.flatMap { (s, e) ->
            if (b <= s || a >= e) listOf(s to e) else listOfNotNull((s to a).takeIf { a > s }, (b to e).takeIf { e > b })
        }
        return pieces
    }

    private fun List<UsageSession>.sessionsOutside(spans: List<Pair<Long, Long>>): List<UsageSession> =
        if (spans.isEmpty()) this else flatMap { x -> outside(x.start, x.end, spans).map { (a, b) -> x.copy(start = a, end = b) } }

    private fun List<ScreenPeriod>.screensOutside(spans: List<Pair<Long, Long>>): List<ScreenPeriod> =
        if (spans.isEmpty()) this else flatMap { x -> outside(x.start, x.end, spans).map { (a, b) -> x.copy(start = a, end = b) } }

    /**
     * @param measured where measurement is known to have run (sorted pieces, see [measuredStretches]). The day is claimed only
     * inside the latest piece that reaches into it: complete only if that piece covers it from midnight to midnight.
     * @param storedRow the row stored under this day's date before this run, if any.
     * @param claimFrom where this run's days begin (the first day it saves, at this zone's midnight).
     */
    private suspend fun saveDay(
        day: LocalDate, zone: ZoneId, measured: List<Pair<Long, Long>>, open: List<UsageSession>, s: BehaviourSettings, modes: ModeHistory?,
        storedRow: UsageDayEntity?, claimFrom: Long,
    ) {
        val from = DailyAggregator.dayStart(day, zone)
        val to = DailyAggregator.dayStart(day.plusDays(1), zone)
        val piece = measured.lastOrNull { it.first < to && it.second > from }
        if (piece == null) {
            // No known measurement reaches into this day (before measurement began, in a lost gap, or with Usage access
            // recorded off): no row, never zeros. Q-R2-1: a row left under this date by a cut at another zone's midnights
            // (for example after an eastward move with a lost gap, the old zone's day whose time now lies in this zone's next
            // day) holds minutes this run counts in another day; it goes, with its per-app rows and rollup, so no minute is
            // counted in two days' totals. F-B (OQ-1 keep): only when all its minutes are backed by what this run re-saves;
            // otherwise it stays, and a possible double count is accepted rather than losing measured minutes.
            if (storedRow != null && cutInAnotherZone(storedRow, from, to, measured, claimFrom) &&
                backedByWhatThisRunSaves(storedRow, measured, claimFrom, open)) {
                val key = day.toString()
                dao.deleteDay(key)
                dao.deleteAppDays(key)
                dao.deleteBehaviourDay(key)
            }
            return
        }
        val (measuredFrom, until) = piece
        val stored = dao.sessionsBetween(from, to)
        val sessions = stored.filter { it.kind == KIND_APP }.map { UsageSession(it.packageName, it.start, it.end) } +
            open.filter { it.end > from && it.start < to }                     // still in use: counted up to now
        val unlocks = stored.filter { it.kind == KIND_UNLOCK }.map { it.start }
        val d = DailyAggregator.aggregate(sessions, unlocks, day, zone, measuredFrom, until)
        if (d.measuredFrom >= to) return                                          // before measurement began: no row, no zeros
        val key = day.toString()
        // updatedAt = how far this day's piece of measurement runs (now, unless a lost gap follows it), so a later run can
        // read the stored rows back as where measurement is known to have run.
        dao.upsertDay(UsageDayEntity(key, d.screenTimeMs, d.sessions, d.unlocks, d.measuredFrom, d.complete, until))
        dao.deleteAppDays(key)
        if (s.perAppDetail) dao.upsertAppDays(d.apps.map { UsageAppDayEntity(key, it.packageName, it.foregroundMs, it.sessions) })
        saveRollup(day, zone, open, s, modes)
    }

    /** The first day (in [zone]) that starts after the oldest kept session, so re-cutting it never drops measured time. */
    private fun firstFullyKeptDay(now: Long, zone: ZoneId): LocalDate {
        val keptFrom = now - SESSIONS_KEPT_DAYS * DAY_MS
        val d = DailyAggregator.dayOf(keptFrom, zone)
        return if (DailyAggregator.dayStart(d, zone) >= keptFrom) d else d.plusDays(1)
    }

    /** Phase 3B: the day's behaviour, rolled up once so Srio never re-scans raw data. */
    private suspend fun saveRollup(day: LocalDate, zone: ZoneId, open: List<UsageSession>, s: BehaviourSettings, modes: ModeHistory?) {
        val from = DailyAggregator.dayStart(day, zone)
        val to = DailyAggregator.dayStart(day.plusDays(1), zone)
        val stored = dao.sessionsBetween(from, to)
        val sessions = stored.filter { it.kind == KIND_APP }.map { UsageSession(it.packageName, it.start, it.end) } +
            open.filter { it.end > from && it.start < to }
        val marks = if (s.notificationAnalysis) {
            db.notifications().getSince(from).filter { it.postedAt < to }.map { e ->
                val n = e.toDomain()
                NotificationMark(n.packageName, ThreadResolver.threadId(n), n.postedAt, opened = e.shadeReaction == com.riyo.app.domain.model.ShadeReaction.OPENED.ordinal)
            }
        } else null
        val r = Rollups.compute(
            day, zone, sessions,
            stored.filter { it.kind == KIND_UNLOCK }.map { it.start },
            stored.filter { it.kind == KIND_SCREEN }.map { ScreenPeriod(it.start, it.end) },
            marks,
            modes?.takeIf { it.coveredFrom < to }?.periods,
            thresholds,
        )
        dao.upsertBehaviourDay(r.toEntity(clock()))
    }

    private suspend fun prune(now: Long, zone: ZoneId, keepHistory: Boolean, perApp: Boolean) =
        pruneByTime(dao, now, zone, keepHistory, perApp)

    /** Clear Behaviour history: every measured session, day and rollup, and where measurement had got to. */
    suspend fun clearHistory() = lock.withLock {
        dao.deleteAllSessions()
        dao.deleteAllDays()
        dao.deleteAllAppDays()
        dao.deleteAllBehaviourDays()
        // Life Tree is built from Behaviour: clearing one clears the other.
        db.life().clearDays(); db.life().clearSnapshots(); db.life().clearRecognitions(); db.life().clearSteps()
        prefs.resetProgress()
    }

    fun observeDays(limit: Int = 60): Flow<List<DayUsage>> = dao.observeDays(limit).map { rows ->
        rows.map { DayUsage(LocalDate.parse(it.day), it.screenTimeMs, it.sessions, it.unlocks, emptyList(), it.measuredFrom, it.complete) }
    }

    /** Daily behaviour rollups, newest first. */
    fun observeRollups(limit: Int = 60): Flow<List<DayRollup>> = dao.observeBehaviourDays(limit).map { rows -> rows.map { it.toRollup() } }

    suspend fun rollups(): List<DayRollup> = dao.getBehaviourDays().map { it.toRollup() }

    fun observeApps(day: LocalDate): Flow<List<AppUsage>> = dao.observeAppDays(day.toString()).map { rows ->
        rows.map { AppUsage(it.packageName, it.foregroundMs, it.sessions) }
    }

    /** Per-app day totals since [from] (for app baselines and category shares). */
    suspend fun appDaysSince(from: LocalDate): Map<LocalDate, List<AppUsage>> =
        dao.appDaysSince(from.toString()).groupBy({ LocalDate.parse(it.day) }, { AppUsage(it.packageName, it.foregroundMs, it.sessions) })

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

private fun List<Int>.enc(): String = joinToString(",")
private fun String.dec(): List<Int> = if (isBlank()) List(24) { 0 } else split(',').map { it.toIntOrNull() ?: 0 }

internal fun DayRollup.toEntity(now: Long) = BehaviourDayEntity(
    day = day.toString(), unlocks = unlocks, checks = checks, quickChecks = quickChecks, returnedSoon = returnedSoon,
    switches = switches, backAndForth = backAndForth, highSwitchHours = highSwitchHours, longestMs = longestMs, longestHour = longestHour,
    repeatedRuns = repeatedRuns, repeatedSessions = repeatedSessions,
    repeatedApps = repeatedApps.entries.joinToString(";") { "${it.key}=${it.value}" },
    bursts = bursts, burstNotifications = burstNotifications, linked = linked, respondedBursts = respondedBursts,
    lateNightMs = lateNightMs, focusMs = focusMs, focusChecks = focusChecks, focusSwitches = focusSwitches, focusLinked = focusLinked,
    hourScreenMin = hourScreenMin.enc(), hourUnlocks = hourUnlocks.enc(), hourChecks = hourChecks.enc(), hourShort = hourShort.enc(),
    hourSwitches = hourSwitches.enc(), hourLinked = hourLinked?.enc(), hourBursts = hourBursts?.enc(), updatedAt = now, tapped = tapped,
)

internal fun BehaviourDayEntity.toRollup() = DayRollup(
    day = LocalDate.parse(day), unlocks = unlocks, checks = checks, quickChecks = quickChecks, returnedSoon = returnedSoon,
    switches = switches, backAndForth = backAndForth, highSwitchHours = highSwitchHours, longestMs = longestMs, longestHour = longestHour,
    repeatedRuns = repeatedRuns, repeatedSessions = repeatedSessions,
    repeatedApps = repeatedApps.split(';').mapNotNull { e -> e.lastIndexOf('=').takeIf { it > 0 }?.let { e.substring(0, it) to (e.substring(it + 1).toIntOrNull() ?: 0) } }.toMap(),
    bursts = bursts, burstNotifications = burstNotifications, linked = linked, respondedBursts = respondedBursts,
    lateNightMs = lateNightMs, focusMs = focusMs, focusChecks = focusChecks, focusSwitches = focusSwitches, focusLinked = focusLinked,
    hourScreenMin = hourScreenMin.dec(), hourUnlocks = hourUnlocks.dec(), hourChecks = hourChecks.dec(), hourShort = hourShort.dec(),
    hourSwitches = hourSwitches.dec(), hourLinked = hourLinked?.dec(), hourBursts = hourBursts?.dec(), tapped = tapped,
)
