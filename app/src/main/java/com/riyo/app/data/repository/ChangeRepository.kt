package com.riyo.app.data.repository

import com.riyo.app.data.local.BehaviourExperimentEntity
import com.riyo.app.data.local.BehaviourGoalEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.DailyAggregator
import com.riyo.app.domain.behaviour.DayData
import com.riyo.app.domain.behaviour.Ease
import com.riyo.app.domain.behaviour.Experiment
import com.riyo.app.domain.behaviour.ExperimentMath
import com.riyo.app.domain.behaviour.ExperimentResult
import com.riyo.app.domain.behaviour.ExperimentStatus
import com.riyo.app.domain.behaviour.ExperimentType
import com.riyo.app.domain.behaviour.Feedback
import com.riyo.app.domain.behaviour.Goal
import com.riyo.app.domain.behaviour.GoalStatus
import com.riyo.app.domain.behaviour.Goals
import com.riyo.app.domain.behaviour.Intervention
import com.riyo.app.domain.behaviour.MetricBaseline
import com.riyo.app.domain.behaviour.MetricSpec
import com.riyo.app.domain.behaviour.Suggestion
import com.riyo.app.domain.behaviour.TimeUse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

/** Why an experiment couldn't start. */
enum class StartProblem(val message: String) {
    HOLD_NOT_ALLOWED("To let Riyo hold notifications, first turn on \"Riyo may hold notifications for approved experiments\" in Behaviour & privacy."),
    NOT_APPROVED("An experiment starts only once you approve it."),
    NO_WINDOW("Holding notifications needs a time window."),
}

/**
 * Phase 3C: goals and experiments the user chose. Everything is measured from Behaviour's own
 * daily data; nothing here changes the phone. Learning is only from explicit answers.
 */
class ChangeRepository(
    private val db: RiyoDatabase,
    private val settings: SettingsRepository,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.change()
    private val usage = db.usage()

    /** Experiments still awaiting approval expire after this many days. */
    val proposalDays = 3L

    /** The approved experiments that hold notifications, for the listener (refreshed on every change). */
    @Volatile var holding: List<Experiment> = emptyList()
        private set

    fun observeExperiments(): Flow<List<Experiment>> = dao.observeExperiments().map { l -> l.mapNotNull { it.toDomain() } }
    fun observeGoals(): Flow<List<Goal>> = dao.observeGoals().map { l -> l.mapNotNull { it.toDomain() } }

    /** Every measured day, as experiments and goals see it (from stored rollups and day totals). */
    suspend fun days(since: LocalDate = today().minusDays(60)): List<DayData> {
        val rollups = usage.getBehaviourDays().associate { LocalDate.parse(it.day) to it.toRollup() }
        val apps = usage.appDaysSince(since.toString()).groupBy({ LocalDate.parse(it.day) }, { it.packageName to it.sessions })
        return usage.getDays().map { d ->
            val day = LocalDate.parse(d.day)
            DayData(day, d.complete, rollups[day], d.screenTimeMs / 60_000, apps[day].orEmpty().toMap())
        }
    }

    private fun today(): LocalDate = DailyAggregator.dayOf(clock(), zone())

    /**
     * Starts an experiment the user approved. Baselines come from the days before it starts.
     * @param approved must be true: nothing starts without the user's explicit yes
     */
    suspend fun start(
        type: ExperimentType, title: String, hypothesis: String, metric: MetricSpec, intervention: Intervention,
        durationDays: Int, target: Double?, approved: Boolean, goalId: Long? = null, suggestionKey: String? = null,
    ): Pair<Long?, StartProblem?> {
        if (!approved) return null to StartProblem.NOT_APPROVED
        if (intervention == Intervention.HOLD_LOW_PRIORITY) {
            if (!settings.current().behaviour.allowHold) return null to StartProblem.HOLD_NOT_ALLOWED
            if (metric.hours.isEmpty()) return null to StartProblem.NO_WINDOW
        }
        val start = today()
        val days = days()
        val b = ExperimentMath.baseline(metric, days, start)
        val now = clock()
        val id = dao.insertExperiment(BehaviourExperimentEntity(
            goalId = goalId, type = type.name, title = title, hypothesis = hypothesis, intervention = intervention.name,
            metric = metric.encode(), target = target, durationDays = durationDays.coerceIn(3, 28), startDay = start.toString(),
            status = ExperimentStatus.ACTIVE.name, baseline = b?.median, baselineLow = b?.low, baselineHigh = b?.high,
            baselineDays = b?.days ?: 0, baselineScreenMin = ExperimentMath.screenBaseline(days, start), approvedAt = now,
            resultValue = null, resultDays = null, resultScreenMin = null, resultConfidence = null, feedback = null, ease = null,
            keep = null, timeUse = null, heldCount = 0, createdAt = now, updatedAt = now,
        ))
        settings.updateMemory { m -> m.copy(accepted = m.accepted + (type to (m.accepted[type] ?: 0) + 1)) }
        refreshHolding()
        return id to null
    }

    /** "Not now" on a suggestion: hidden for 14 days, and counted (twice = that type isn't suggested again). */
    suspend fun decline(s: Suggestion) {
        settings.updateMemory { m ->
            m.copy(declined = m.declined + (s.type to (m.declined[s.type] ?: 0) + 1), hidden = m.hidden + (s.key to clock() + 14 * 86_400_000L))
        }
    }

    suspend fun stop(id: Long) = update(id) { it.copy(status = ExperimentStatus.STOPPED.name) }.also { refreshHolding() }

    suspend fun feedback(id: Long, f: Feedback) {
        val e = dao.experiment(id) ?: return
        val type = ExperimentType.entries.firstOrNull { it.name == e.type } ?: return
        val old = e.feedback?.let { o -> Feedback.entries.firstOrNull { it.name == o } }
        update(id) { it.copy(feedback = f.name) }
        settings.updateMemory { m ->
            fun MutableMap<ExperimentType, Int>.bump(d: Int) { this[type] = ((this[type] ?: 0) + d).coerceAtLeast(0) }
            val useful = m.useful.toMutableMap(); val notUseful = m.notUseful.toMutableMap()
            if (old == Feedback.USEFUL) useful.bump(-1); if (old == Feedback.NOT_USEFUL) notUseful.bump(-1)
            if (f == Feedback.USEFUL) useful.bump(1); if (f == Feedback.NOT_USEFUL) notUseful.bump(1)
            m.copy(useful = useful, notUseful = notUseful)
        }
    }

    suspend fun reflect(id: Long, ease: Ease?, keep: Boolean?, timeUse: List<TimeUse>?) = update(id) {
        it.copy(ease = ease?.name ?: it.ease, keep = keep ?: it.keep, timeUse = timeUse?.joinToString(",") { t -> t.name } ?: it.timeUse)
    }

    suspend fun countHeld(id: Long) = dao.countHeld(id)

    private suspend fun update(id: Long, change: (BehaviourExperimentEntity) -> BehaviourExperimentEntity) {
        val e = dao.experiment(id) ?: return
        dao.updateExperiment(change(e).copy(updatedAt = clock()))
    }

    /** A goal: a measurable metric and a target, from today. */
    suspend fun createGoal(title: String, metric: MetricSpec, target: Double, endDay: LocalDate? = null): Long {
        val start = today()
        val b = ExperimentMath.baseline(metric, days(), start)
        val now = clock()
        return dao.insertGoal(BehaviourGoalEntity(title = title, metric = metric.encode(), baseline = b?.median, baselineLow = b?.low,
            baselineHigh = b?.high, baselineDays = b?.days ?: 0, target = target, startDay = start.toString(), endDay = endDay?.toString(),
            status = GoalStatus.ACTIVE.name, createdAt = now, updatedAt = now))
    }

    suspend fun setGoalStatus(id: Long, status: GoalStatus) {
        val g = dao.goals().firstOrNull { it.id == id } ?: return
        dao.updateGoal(g.copy(status = status.name, updatedAt = clock()))
    }

    /**
     * Brings lifecycles up to date: experiments whose last day is over are COMPLETED with their result
     * frozen; proposals never approved EXPIRE; goals past their end become COMPLETED (target met) or EXPIRED.
     */
    suspend fun refresh() {
        val today = today()
        val days = days()
        dao.experiments().forEach { e ->
            val x = e.toDomain() ?: return@forEach
            when {
                x.status == ExperimentStatus.ACTIVE && today.isAfter(x.endDay) -> {
                    val r = ExperimentMath.result(x.metric, x.baseline, x.baselineScreenMin, days, x.startDay, x.endDay)
                    dao.updateExperiment(e.copy(status = ExperimentStatus.COMPLETED.name, resultValue = r?.value, resultDays = r?.days ?: 0,
                        resultScreenMin = r?.screenMin, resultConfidence = (r?.confidence ?: Confidence.INSUFFICIENT_DATA).name, updatedAt = clock()))
                }
                x.status == ExperimentStatus.PROPOSED && x.createdAt < clock() - proposalDays * 86_400_000L ->
                    dao.updateExperiment(e.copy(status = ExperimentStatus.EXPIRED.name, updatedAt = clock()))
            }
        }
        dao.goals().forEach { g ->
            val goal = g.toDomain() ?: return@forEach
            if (goal.status == GoalStatus.ACTIVE && goal.endDay != null && today.isAfter(goal.endDay)) {
                val met = Goals.current(goal, days)?.let { Goals.met(goal, it.first) } == true
                dao.updateGoal(g.copy(status = (if (met) GoalStatus.COMPLETED else GoalStatus.EXPIRED).name, updatedAt = clock()))
            }
        }
        refreshHolding()
    }

    /** The live result of an experiment (so far, or frozen once it's over). */
    fun resultOf(e: Experiment, days: List<DayData>): ExperimentResult? = e.result
        ?: ExperimentMath.result(e.metric, e.baseline, e.baselineScreenMin, days, e.startDay, minOf(e.endDay, today()))

    suspend fun refreshHolding() {
        holding = if (!settings.current().behaviour.allowHold) emptyList()
        else dao.experiments().mapNotNull { it.toDomain() }.filter { it.status == ExperimentStatus.ACTIVE && it.intervention == Intervention.HOLD_LOW_PRIORITY }
    }

    /** Part of "Clear Behaviour history". */
    suspend fun clearAll() {
        dao.deleteAllExperiments(); dao.deleteAllGoals(); holding = emptyList()
    }
}

internal fun BehaviourExperimentEntity.toDomain(): Experiment? {
    val m = MetricSpec.decode(metric) ?: return null
    val b = baseline?.let { MetricBaseline(it, baselineLow ?: it, baselineHigh ?: it, baselineDays) }
    val conf = resultConfidence?.let { c -> Confidence.entries.firstOrNull { it.name == c } }
    val result = if (resultConfidence != null) {
        val v = resultValue
        if (v == null) null else ExperimentResult(
            v, resultDays ?: 0, b,
            b?.let { when { v < it.low -> com.riyo.app.domain.behaviour.Change.LOWER; v > it.high -> com.riyo.app.domain.behaviour.Change.HIGHER
                else -> com.riyo.app.domain.behaviour.Change.ABOUT_THE_SAME } },
            b?.median?.takeIf { it > 0 }?.let { (v - it) / it }, conf ?: Confidence.INSUFFICIENT_DATA, resultScreenMin, baselineScreenMin,
        )
    } else null
    return Experiment(
        id = id, goalId = goalId, type = ExperimentType.entries.firstOrNull { it.name == type } ?: ExperimentType.CUSTOM,
        title = title, hypothesis = hypothesis, intervention = Intervention.entries.firstOrNull { it.name == intervention } ?: Intervention.SELF_DIRECTED,
        metric = m, target = target, durationDays = durationDays, startDay = LocalDate.parse(startDay),
        status = ExperimentStatus.entries.firstOrNull { it.name == status } ?: ExperimentStatus.STOPPED,
        baseline = b, baselineScreenMin = baselineScreenMin, approvedAt = approvedAt, result = result,
        feedback = feedback?.let { f -> Feedback.entries.firstOrNull { it.name == f } },
        ease = ease?.let { x -> Ease.entries.firstOrNull { it.name == x } }, keep = keep,
        timeUse = timeUse.orEmpty().split(',').mapNotNull { t -> TimeUse.entries.firstOrNull { it.name == t } },
        heldCount = heldCount, createdAt = createdAt,
    )
}

internal fun BehaviourGoalEntity.toDomain(): Goal? {
    val m = MetricSpec.decode(metric) ?: return null
    return Goal(id, title, m, baseline?.let { MetricBaseline(it, baselineLow ?: it, baselineHigh ?: it, baselineDays) }, target,
        LocalDate.parse(startDay), endDay?.let(LocalDate::parse), GoalStatus.entries.firstOrNull { it.name == status } ?: GoalStatus.CANCELLED, createdAt)
}
