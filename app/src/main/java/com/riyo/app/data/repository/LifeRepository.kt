package com.riyo.app.data.repository

import com.riyo.app.data.local.LifeDayEntity
import com.riyo.app.data.local.LifeRecognitionEntity
import com.riyo.app.data.local.LifeSnapshotEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.behaviour.AttentionCategory
import com.riyo.app.domain.behaviour.Change
import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.ExperimentStatus
import com.riyo.app.domain.life.Atmosphere
import com.riyo.app.domain.life.BranchState
import com.riyo.app.domain.life.Completeness
import com.riyo.app.domain.life.Domain
import com.riyo.app.domain.life.LeafType
import com.riyo.app.domain.life.LifeDay
import com.riyo.app.domain.life.LifeDayAggregator
import com.riyo.app.domain.life.LifeMood
import com.riyo.app.domain.life.LifeReading
import com.riyo.app.domain.life.LifeState
import com.riyo.app.domain.life.LifeStateEngine
import com.riyo.app.domain.life.Recognition
import com.riyo.app.domain.life.RecognitionKind
import com.riyo.app.domain.life.RecognitionLevel
import com.riyo.app.domain.life.Recognitions
import com.riyo.app.domain.life.Season
import com.riyo.app.domain.life.UsageTotals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Life Tree storage and the daily job (plan §5): RAW → life_days (aggregate, incremental) → life_snapshots
 * (LifeState replayed day by day so slow parts move as they would) → recognitions. Runs in the
 * background (on open, on day rollover, every 15 minutes while the page is open); the UI only reads.
 *
 * S6c (X11-1): Tio reads no Dio notification rows. The per-day surfaced and held counts are no longer counted here: a day
 * that is rebuilt keeps the numbers already stored for it (S6-9, Q-B a), a new day has none (never a zero), and the
 * notifications-only completeness input is off (the LIMITED state code stays, unreachable from real data).
 * [notifications] is still passed in by the app container but is not read.
 */
class LifeRepository(
    private val db: RiyoDatabase,
    private val settings: SettingsRepository,
    private val behaviour: BehaviourRepository,
    @Suppress("unused") private val notifications: NotificationRepository,
    private val change: ChangeRepository,
    /** Health Connect (optional; nothing without the user's permission). */
    private val health: HealthData = NoHealth,
) {
    private val dao = db.life()
    private val lock = Mutex()

    companion object {
        /** Bump when the engines change: snapshots are rebuilt from the stored days. */
        const val VERSION = 1
        private const val DAY = 86_400_000L
    }

    fun observeStates(): Flow<List<LifeState>> = dao.observeSnapshots().map { rows -> rows.mapNotNull { runCatching { it.toDomain() }.getOrNull() } }
    fun observeRecognitions(): Flow<List<Recognition>> = dao.observeRecognitions().map { rows -> rows.mapNotNull { runCatching { it.toDomain() }.getOrNull() } }
    suspend fun days(): List<LifeDay> = dao.days().map { it.toDomain() }

    /** Steps (only with permission): add to the local hour. */
    suspend fun addSteps(at: Long, n: Int, zone: ZoneId = ZoneId.systemDefault()) {
        if (n <= 0) return
        val hour = Instant.ofEpochMilli(at).atZone(zone).withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()
        dao.ensureStepHour(hour); dao.addSteps(hour, n)
    }

    /** "Clear Tio history": every Life Tree table. Behaviour measurement itself is unaffected. */
    suspend fun clearAll() { dao.clearDays(); dao.clearSnapshots(); dao.clearRecognitions(); dao.clearSteps() }

    /**
     * Bring Life Tree up to date. Days older than the kept sessions (14) are final once stored (their rest
     * window can't be measured again); recent days and today are rebuilt.
     */
    suspend fun refresh(
        categoryOf: (String) -> AttentionCategory,
        usageAccess: Boolean,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): LifeReading? = lock.withLock {
        val s = settings.current()
        val b = s.behaviour
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // Contract v4 Decision 5: Trio days and snapshots 365 days (2 without history), step hours 90 days.
        val keepFrom = today.minusDays(if (b.keepHistory) 364 else 1)
        dao.deleteDaysBefore(keepFrom.toString()); dao.deleteSnapshotsBefore(keepFrom.toString())
        val stepsFrom = maxOf(keepFrom, today.minusDays(89))
        dao.deleteStepsBefore(stepsFrom.atStartOfDay(zone).toInstant().toEpochMilli())

        val stored = dao.days().associateBy { it.day }
        val usage = db.usage().getDays().associateBy { it.day }
        val rollups = behaviour.rollups().associateBy { it.day }
        val apps = behaviour.appDaysSince(keepFrom)
        val sessionsFrom = today.minusDays(13)
        // Health Connect: the last 30 days (what Android lets an app read back), only what the user allowed.
        val healthDays = runCatching { health.days(today.minusDays(29).coerceAtLeast(keepFrom), today, zone) }.getOrDefault(emptyMap())
        val firstDay = (usage.keys.map(LocalDate::parse) + stored.keys.map(LocalDate::parse) + healthDays.keys).minOrNull()?.coerceAtLeast(keepFrom)

        val rows = ArrayList<LifeDayEntity>()
        if (firstDay != null) {
            var d: LocalDate = firstDay
            while (!d.isAfter(today)) {
                val key = d.toString()
                val old = stored[key]
                if (old == null || d >= sessionsFrom) {
                    val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
                    val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    val screens = if (d >= sessionsFrom.minusDays(1)) behaviour.checks(start - 6 * 3_600_000L, end + 3 * 3_600_000L).second else emptyList()
                    val sessions = if (d >= sessionsFrom) behaviour.sessions(start, end) else emptyList()
                    val steps = if (s.stepsEnabled) dao.stepHours(start, end).takeIf { it.isNotEmpty() }?.let { hs -> IntArray(24).also { a ->
                        hs.forEach { h -> a[Instant.ofEpochMilli(h.hour).atZone(zone).hour] += h.steps } } } else null
                    val totals = usage[key]?.let { UsageTotals(it.screenTimeMs, it.unlocks, it.measuredFrom, it.complete) }
                    val built = LifeDayAggregator.build(
                        d, zone, now, totals, rollups[d], apps[d].orEmpty().associate { it.packageName to it.foregroundMs }, categoryOf,
                        screens, sessions, b.firstMeasuredAt, b.lastCollectedAt,
                        // S6c (S6-9, Q-B a): the stored counts carry forward unchanged; nothing is counted from notifications.
                        old?.notifSurfaced, old?.notifHeld,
                        steps, null,
                    )
                    // Never lose what was measured: keep a stored rest window if it can't be measured any more.
                    val merged = if (old != null && built.restMs == null && old.restMs != null)
                        built.copy(restStart = old.restStart, restEnd = old.restEnd, restMs = old.restMs) else built
                    rows += HealthMerge.merge(merged, healthDays[d]).toEntity(now)
                } else healthDays[d]?.let { h -> rows += HealthMerge.merge(old.toDomain(), h).toEntity(now) }      // a final day, newer health data
                d = d.plusDays(1)
            }
        }
        if (rows.isNotEmpty()) dao.upsertDays(rows)

        // Snapshots: replay from the first day that changed (or everything after an engine change).
        val days = dao.days().map { it.toDomain() }
        if (days.isEmpty()) return@withLock null
        val snaps = dao.snapshots().associateBy { it.day }
        val rebuildAll = snaps.values.any { it.version != VERSION }
        val firstMissing = days.firstOrNull { it.day.toString() !in snaps }?.day ?: today
        val from = if (rebuildAll || snaps.isEmpty()) days.first().day else minOf(sessionsFrom, firstMissing).coerceAtLeast(days.first().day)
        // S6c (X11-1 C keep): the notifications-only input is off; LifeStateEngine keeps its LIMITED branch.
        val notificationsOnly = false
        var prev: LifeState? = snaps[from.minusDays(1).toString()]?.takeIf { !rebuildAll }?.toDomain()
        val out = ArrayList<LifeSnapshotEntity>()
        var last: LifeReading? = null
        for (d in days.map { it.day }.filter { !it.isBefore(from) }) {
            val r = LifeStateEngine.read(days, d, zone, prev, usageAccess, notificationsOnly)
            out += r.state.toEntity()
            prev = r.state
            last = r
        }
        if (out.isNotEmpty()) dao.upsertSnapshots(out)

        // Recognition.
        last?.let { r ->
            val previous = dao.recognitions().mapNotNull { runCatching { it.toDomain() }.getOrNull() }.associateBy { it.kind }
            val improved = change.observeExperiments().first().count { e ->
                e.status == ExperimentStatus.COMPLETED && e.result?.change == (if (e.metric.kind.lowerIsBetter) Change.LOWER else Change.HIGHER)
            }
            val recs = Recognitions.evaluate(days, today, zone, r.patterns, improved, previous)
            dao.upsertRecognitions(recs.map { LifeRecognitionEntity(it.kind.name, it.level.name, it.since.toString(), it.evidence, it.days, now) })
            dao.deleteRecognitionsExcept(recs.map { it.kind.name }.ifEmpty { listOf("") })
        }
        last
    }

    // ---------------------------------------------------------------- mapping

    private fun LifeDay.toEntity(now: Long) = LifeDayEntity(
        day.toString(), coverage, screenMs, unlocks, checks, switches, repeatedRuns, longestFocusMs, focusStretches, lateNightMs, firstUseMin, lastUseMin,
        restStart, restEnd, restMs, awayMs, longestAwayMs, domainMinutes.entries.joinToString(",") { "${it.key.name}=${it.value}" },
        notifSurfaced, notifHeld, steps, activeMin, hourScreenMin?.joinToString(","), focusModeMs, now, restMeasured, exerciseMin,
    )

    private fun LifeDayEntity.toDomain() = LifeDay(
        LocalDate.parse(day), coverage, screenMs, unlocks, checks, switches, repeatedRuns, longestFocusMs, focusStretches, lateNightMs, firstUseMin, lastUseMin,
        restStart, restEnd, restMs, awayMs, longestAwayMs,
        domainMinutes.split(',').mapNotNull { p -> p.split('=').takeIf { it.size == 2 }?.let { (k, v) -> runCatching { Domain.valueOf(k) to v.toInt() }.getOrNull() } }.toMap(),
        notifSurfaced, notifHeld, steps, activeMin, hourScreenMin?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 24 }, focusModeMs, restMeasured, exerciseMin,
    )

    private fun LifeState.toEntity() = LifeSnapshotEntity(
        day.toString(), VERSION, mood.name, root, trunk, water, branches.entries.joinToString(",") { "${it.key.name}=${it.value.name}" },
        leaf?.name, season?.name, seasonSince?.toString(), seasonCandidate?.name, candidateSince?.toString(), atmosphere.name, atmosphereIntensity,
        confidence.name, completeness.name, evidenceCount, growth, soil, returnedMin,
    )

    private fun LifeSnapshotEntity.toDomain() = LifeState(
        LocalDate.parse(day), LifeMood.valueOf(mood), root, trunk, water,
        branches.split(',').mapNotNull { p -> p.split('=').takeIf { it.size == 2 }?.let { (k, v) -> runCatching { Domain.valueOf(k) to BranchState.valueOf(v) }.getOrNull() } }.toMap(),
        leaf?.let(LeafType::valueOf), season?.let(Season::valueOf), seasonSince?.let(LocalDate::parse), seasonCandidate?.let(Season::valueOf),
        candidateSince?.let(LocalDate::parse), Atmosphere.valueOf(atmosphere), atmosphereIntensity, Confidence.valueOf(confidence),
        Completeness.valueOf(completeness), evidenceCount, growth, soil, returnedMin,
    )

    private fun LifeRecognitionEntity.toDomain() = Recognition(RecognitionKind.valueOf(kind), RecognitionLevel.valueOf(level), LocalDate.parse(since), evidence, days)
}
