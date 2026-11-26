package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.prefs.BehaviourSettings
import com.riyo.app.domain.behaviour.AppCategories
import com.riyo.app.domain.behaviour.AppEvidence
import com.riyo.app.domain.behaviour.AttentionCategory
import com.riyo.app.domain.behaviour.Baseline
import com.riyo.app.domain.behaviour.byNowFromRollups
import com.riyo.app.domain.behaviour.BaselineStatus
import com.riyo.app.domain.behaviour.BehaviourHistory
import com.riyo.app.domain.behaviour.BehaviourMetrics
import com.riyo.app.domain.behaviour.BehaviourPattern
import com.riyo.app.domain.behaviour.BehaviourProfile
import com.riyo.app.domain.behaviour.DailyAggregator
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.DayTypes
import com.riyo.app.domain.behaviour.DayUsage
import com.riyo.app.domain.behaviour.Insight
import com.riyo.app.domain.behaviour.InsightEngine
import com.riyo.app.domain.behaviour.ModePeriod
import com.riyo.app.domain.behaviour.PatternEngine
import com.riyo.app.domain.behaviour.ProfileDimension
import com.riyo.app.domain.behaviour.RhythmLane
import com.riyo.app.domain.behaviour.RhythmLanes
import com.riyo.app.domain.behaviour.SrioBuilder
import com.riyo.app.domain.behaviour.SrioDayModel
import com.riyo.app.domain.behaviour.SrioText
import com.riyo.app.domain.behaviour.TodayBehaviour
import com.riyo.app.domain.behaviour.TodayVsUsual
import com.riyo.app.domain.behaviour.TypeSummary
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

enum class SrioTab(val label: String) { TODAY("Today"), WEEK("7 Days"), MONTH("30 Days") }

/** An experiment with where it stands (live while active, frozen once over). */
data class ExperimentView(
    val experiment: com.riyo.app.domain.behaviour.Experiment,
    val result: com.riyo.app.domain.behaviour.ExperimentResult?,
    val dayNumber: Int,
    val daysLeft: Int,
)

/** A goal with its current value (mean of recent complete days since it started). */
data class GoalView(val goal: com.riyo.app.domain.behaviour.Goal, val current: Double?, val days: Int, val met: Boolean, val progress: Float)

/** One past day in History: its totals, and its rollup when there is one. */
data class HistoryDay(val day: LocalDate, val screenMs: Long, val sessions: Int, val complete: Boolean, val rollup: DayRollup?)

/** What Srio shows. Only measured values; anything not measured is absent, never zero. */
data class SrioState(
    val loaded: Boolean = false,
    val settings: BehaviourSettings = BehaviourSettings(),
    val access: Boolean = false,
    /** Days that can be explored in detail (sessions kept), newest first. */
    val selectable: List<LocalDate> = emptyList(),
    val day: SrioDayModel? = null,
    /** The selected day's behaviour rollup. */
    val rollup: DayRollup? = null,
    val lanes: List<RhythmLane> = emptyList(),
    /** Focus / Work mode periods on the selected day (null = mode history didn't cover it). */
    val focusPeriods: List<ModePeriod>? = null,
    /** The one observation Today shows (MEDIUM confidence or better), if any. */
    val headline: Insight? = null,
    val todayInsights: List<Insight> = emptyList(),
    /** Active patterns with their explanation. */
    val patterns: List<Pair<BehaviourPattern, Insight>> = emptyList(),
    /** Comparable days so far / needed, when patterns can't be looked for yet. */
    val patternsForming: Pair<Int, Int>? = null,
    val profile: List<ProfileDimension> = emptyList(),
    val types: List<TypeSummary> = emptyList(),
    /** The previous days, newest first (up to 30). */
    val history: List<HistoryDay> = emptyList(),
    /** Phase 3C. */
    val suggestions: List<com.riyo.app.domain.behaviour.Suggestion> = emptyList(),
    val experiments: List<ExperimentView> = emptyList(),
    val goals: List<GoalView> = emptyList(),
    val trends: List<com.riyo.app.domain.behaviour.Trend> = emptyList(),
    val trendDaysNeeded: Int = 0,
    /** Apps used recently (for "one app" experiments and goals), most used first. */
    val recentApps: List<Pair<String, String>> = emptyList(),
    /** The selected day against your usual day of its type (by this time, for today). Null = no baseline yet. */
    val vsUsual: com.riyo.app.domain.behaviour.TodayVsUsual? = null,
    /** Complete days of the same type, newest first: "your usual" for checks, switches and stretches. */
    val comparable: List<DayRollup> = emptyList(),
    val now: Long = System.currentTimeMillis(),
) {
    val active: List<ExperimentView> get() = experiments.filter { it.experiment.status == com.riyo.app.domain.behaviour.ExperimentStatus.ACTIVE }
    val finished: List<ExperimentView> get() = experiments.filter {
        it.experiment.status == com.riyo.app.domain.behaviour.ExperimentStatus.COMPLETED || it.experiment.status == com.riyo.app.domain.behaviour.ExperimentStatus.STOPPED
    }
    val ready: Boolean get() = settings.enabled && access
}

/**
 * Srio (Phase 3B): "What did you do with your attention, and what patterns are emerging?"
 * Reads precomputed daily rollups (never raw Android events, never notification content); only the
 * selected day's own sessions are read, for its lanes and apps. A mirror, not a judge.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SrioViewModel(private val c: AppContainer) : ViewModel() {
    private val access = MutableStateFlow(c.behaviour.hasAccess())
    private val selected = MutableStateFlow<LocalDate?>(null)
    private val ticker = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }
    val tab = MutableStateFlow(SrioTab.TODAY)

    /** Riyo's evidence about apps: recomputed only when notifications change, not on every render. */
    private val evidence = c.repository.observeAll().map { evidence(it) }.distinctUntilChanged()

    private data class Input(
        val s: BehaviourSettings, val days: List<DayUsage>, val rollups: List<DayRollup>,
        val sel: LocalDate?, val access: Boolean, val now: Long, val evidence: Map<String, AppEvidence>,
        val experiments: List<com.riyo.app.domain.behaviour.Experiment>, val goals: List<com.riyo.app.domain.behaviour.Goal>,
    )

    private data class Stored(
        val s: BehaviourSettings, val days: List<DayUsage>, val rollups: List<DayRollup>,
        val experiments: List<com.riyo.app.domain.behaviour.Experiment>, val goals: List<com.riyo.app.domain.behaviour.Goal>,
    )

    val state: StateFlow<SrioState> = combine(
        combine(c.settings.settings, c.behaviour.observeDays(60), c.behaviour.observeRollups(60), c.change.observeExperiments(), c.change.observeGoals()) {
            p, d, r, e, g -> Stored(p.behaviour, d, r, e, g)
        },
        selected, access, ticker, evidence,
    ) { st, sel, hasAccess, now, ev -> Input(st.s, st.days, st.rollups, sel, hasAccess, now, ev, st.experiments, st.goals) }
        .mapLatest { build(it) }
        .storageRead(c, "SrioViewModel.state").flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SrioState())

    private suspend fun build(i: Input): SrioState {
        val base = SrioState(loaded = true, settings = i.s, access = i.access, now = i.now)
        if (!i.s.enabled || !i.access) return base
        val zone = ZoneId.systemDefault()
        val today = DailyAggregator.dayOf(i.now, zone)
        val keptFrom = c.behaviour.sessionsKeptFrom(today)
        val selectable = i.days.map { it.day }.filter { it >= keptFrom }
        val date = i.sel?.takeIf { it in selectable } ?: today
        val isToday = date == today
        val dayFrom = DailyAggregator.dayStart(date, zone)
        val dayTo = DailyAggregator.dayStart(date.plusDays(1), zone)
        val complete = i.days.filter { it.complete }.map { it.day }.toSet()
        val rollupOf = i.rollups.associateBy { it.day }
        val categoryOf: (String) -> AttentionCategory = { pkg ->
            AppCategories.resolve(AttentionCategory.fromName(i.s.appCategories[pkg]), i.evidence[pkg], c.apps.declaredCategory(pkg)).first
        }

        // Only the selected day's raw rows (lanes, apps); everything else comes from rollups.
        val sessions = c.behaviour.sessions(dayFrom, minOf(dayTo, i.now))
        val (unlocks, screens) = c.behaviour.checks(dayFrom, minOf(dayTo, i.now))
        val modes = c.settings.modeHistory(i.now)?.takeIf { it.coveredFrom < dayTo }?.periods
        val rollup = rollupOf[date]

        var vsUsual: TodayVsUsual? = null
        val day = i.days.firstOrNull { it.day == date }?.let { usage ->
            var comparison: String? = null
            var forming: String? = null
            var available: Long? = null
            when (val status = Baseline.status(i.days, date)) {
                is BaselineStatus.Forming -> forming = SrioText.forming(status)
                is BaselineStatus.Ready -> {
                    val vs = if (isToday) Baseline.byNowFromRollups(i.days, rollupOf, today, i.now, zone, usage.screenTimeMs)
                    else if (usage.complete) TodayVsUsual(usage.screenTimeMs, status.usualMs, status.days, status.type) else null
                    if (vs != null) {
                        vsUsual = vs
                        comparison = if (isToday) SrioText.comparison(vs) else SrioText.dayComparison(vs)
                        available = BehaviourMetrics.available(vs)
                    } else if (isToday) forming = SrioText.forming(com.riyo.app.domain.behaviour.BaselineStatus.Forming(status.type, 0, Baseline.need(status.type)))
                }
            }
            SrioBuilder.day(
                usage = usage, apps = c.behaviour.observeApps(date).first(), sessions = sessions, unlocks = unlocks, screens = screens,
                notifications = null, isToday = isToday, zone = zone, label = c.apps::label, declaredCategory = c.apps::declaredCategory,
                userCategories = i.s.appCategories, evidence = i.evidence, ownPackage = c.apps.ownPackage, perApp = i.s.perAppDetail,
                comparison = comparison, forming = forming, availableMs = available,
            ).copy(afterNotifications = rollup?.linked)
        }

        // Patterns, insights and the profile: from rollups of complete, comparable days.
        val history = BehaviourHistory.of(i.rollups, complete, today)
        val patterns = PatternEngine.detect(history).filter { (i.s.patternsHidden[it.key] ?: 0L) <= i.now }
        val appDays = c.behaviour.appDaysSince(today.minusDays(BehaviourHistory.WINDOW_DAYS))
        val appUsual = history.days.map { d -> appDays[d.day].orEmpty().associate { it.packageName to it.sessions.toLong() } }.let { perDay ->
            perDay.flatMap { it.keys }.toSet().associateWith { pkg -> perDay.map { it[pkg] ?: 0L } }
        }
        val todayApps = (appDays[date] ?: emptyList()).filter { it.sessions >= 5 && it.packageName != c.apps.ownPackage }
            .associate { it.packageName to it.sessions }
        val todayInsights = rollup?.let {
            InsightEngine.todayVsUsual(TodayBehaviour(it, java.time.Instant.ofEpochMilli(i.now).atZone(zone).hour, isToday),
                if (isToday) history else BehaviourHistory.of(i.rollups, complete, date), todayApps, appUsual, c.apps::label)
        }.orEmpty()
        val patternInsights = patterns.map { it to InsightEngine.fromPattern(it, c.apps::label) }
        val profileDays = history.all.sortedByDescending { it.day }
        val shares = listOf(AttentionCategory.COMMUNICATION, AttentionCategory.ENTERTAINMENT).associateWith { cat ->
            profileDays.mapNotNull { d ->
                val apps = appDays[d.day].orEmpty().filter { it.packageName != c.apps.ownPackage }
                val total = apps.sumOf { it.foregroundMs }
                if (total <= 0) null else apps.filter { categoryOf(it.packageName) == cat }.sumOf { it.foregroundMs }.toDouble() / total
            }
        }

        return base.copy(
            selectable = selectable,
            day = day,
            rollup = rollup,
            lanes = RhythmLanes.build(date, zone, sessions, categoryOf, c.apps.ownPackage, rollup, modes),
            focusPeriods = modes?.filter { it.mode in setOf("FOCUS", "WORK") && it.end > dayFrom && it.start < dayTo },
            headline = InsightEngine.headline(todayInsights, patternInsights.map { it.second }),
            todayInsights = todayInsights,
            patterns = patternInsights,
            patternsForming = if (history.enough) null else history.days.size to history.need,
            profile = BehaviourProfile.build(profileDays, shares),
            types = DayTypes.summarize(i.rollups, complete),
            history = i.days.filter { it.day < today }.take(30).map { HistoryDay(it.day, it.screenTimeMs, it.sessions, it.complete, rollupOf[it.day]) },
            vsUsual = vsUsual,
            comparable = (if (isToday) history else BehaviourHistory.of(i.rollups, complete, date)).days,
        ).withChange(i, patterns, today, appDays)
    }

    /** Phase 3C: suggestions (from evidence), experiments, goals and trends. Measured from stored daily data only. */
    private suspend fun SrioState.withChange(
        i: Input, patterns: List<BehaviourPattern>, today: LocalDate, appDays: Map<LocalDate, List<com.riyo.app.domain.behaviour.AppUsage>>,
    ): SrioState {
        val data = c.change.days()
        val views = i.experiments.filter { it.status != com.riyo.app.domain.behaviour.ExperimentStatus.EXPIRED }.map { e ->
            ExperimentView(e, c.change.resultOf(e, data), e.dayNumber(today), e.daysLeft(today))
        }
        val goals = i.goals.filter { it.status == com.riyo.app.domain.behaviour.GoalStatus.ACTIVE || it.status == com.riyo.app.domain.behaviour.GoalStatus.COMPLETED }
            .map { g ->
                val cur = com.riyo.app.domain.behaviour.Goals.current(g, data)
                GoalView(g, cur?.first, cur?.second ?: 0, cur?.let { com.riyo.app.domain.behaviour.Goals.met(g, it.first) } == true,
                    cur?.let { com.riyo.app.domain.behaviour.Goals.progress(g, it.first) } ?: 0f)
            }
        val suggestions = if (!i.s.allowSuggestions) emptyList()
        else com.riyo.app.domain.behaviour.Suggestions.from(patterns, i.s.memory, i.experiments, i.now, c.apps::label)
        val recentApps = appDays.filterKeys { it >= today.minusDays(7) }.values.flatten().filter { it.packageName != c.apps.ownPackage }
            .groupBy { it.packageName }.mapValues { (_, l) -> l.sumOf { it.sessions } }.entries.sortedByDescending { it.value }.take(8)
            .map { it.key to c.apps.label(it.key) }
        return copy(
            suggestions = suggestions, experiments = views, goals = goals,
            trends = com.riyo.app.domain.behaviour.Trends.of(data, today),
            trendDaysNeeded = com.riyo.app.domain.behaviour.Trends.needed(data, today),
            recentApps = recentApps,
        )
    }

    // ------------------------------------------------------------ Phase 3C actions (every start needs approved = true)

    /** The user approved this experiment in the confirmation dialog. */
    fun start(
        type: com.riyo.app.domain.behaviour.ExperimentType, title: String, hypothesis: String, metric: com.riyo.app.domain.behaviour.MetricSpec,
        intervention: com.riyo.app.domain.behaviour.Intervention, days: Int, target: Double?, approved: Boolean, onDone: (String) -> Unit,
    ) = viewModelScope.launch {
        val (_, problem) = c.change.start(type, title, hypothesis, metric, intervention, days, target, approved)
        onDone(problem?.message ?: "Experiment started. Riyo will measure it; nothing else changes${
            if (intervention == com.riyo.app.domain.behaviour.Intervention.HOLD_LOW_PRIORITY) " except holding low-priority notifications in its window" else ""}.")
    }

    fun notNow(s: com.riyo.app.domain.behaviour.Suggestion) = viewModelScope.launch { c.change.decline(s) }
    fun stop(id: Long) = viewModelScope.launch { c.change.stop(id) }
    fun feedback(id: Long, f: com.riyo.app.domain.behaviour.Feedback) = viewModelScope.launch { c.change.feedback(id, f) }
    fun reflect(id: Long, ease: com.riyo.app.domain.behaviour.Ease?, keep: Boolean?, timeUse: List<com.riyo.app.domain.behaviour.TimeUse>?) =
        viewModelScope.launch { c.change.reflect(id, ease, keep, timeUse) }
    fun createGoal(title: String, metric: com.riyo.app.domain.behaviour.MetricSpec, target: Double, days: Int?) = viewModelScope.launch {
        c.change.createGoal(title, metric, target, days?.let { LocalDate.now().plusDays(it - 1L) })
    }
    fun setGoalStatus(id: Long, s: com.riyo.app.domain.behaviour.GoalStatus) = viewModelScope.launch { c.change.setGoalStatus(id, s) }

    /** A baseline preview for the create sheet (what "your usual" is before starting). */
    // A storage failure is the explicit state; the null is never seen as "no baseline" (the storage-read screen replaces every screen).
    suspend fun baselineFor(metric: com.riyo.app.domain.behaviour.MetricSpec): com.riyo.app.domain.behaviour.MetricBaseline? =
        c.reads.read("SrioViewModel.baselineFor", { null }) { com.riyo.app.domain.behaviour.ExperimentMath.baseline(metric, c.change.days(), LocalDate.now()) }

    private fun evidence(notes: List<RiyoNotification>): Map<String, AppEvidence> = SrioBuilder.evidence(notes.map { n ->
        val type = n.event?.type
        Triple(
            n.packageName,
            n.conversation != null && type?.isFinancial != true && type != EventType.OTP,
            when {
                type == EventType.DELIVERY -> "DELIVERY"
                type?.isFinancial == true && type != EventType.OTP -> "MONEY"
                else -> null
            },
        )
    })

    // ---- Phase 5D: Flow Guard (on?, held today) ----
    val flowGuard: StateFlow<Pair<Boolean, Int>> = c.settings.settings.map { s ->
        s.flowGuard to (if (s.flowHeldDay == LocalDate.now().toString()) s.flowHeldCount else 0)
    }.storageRead(c, "SrioViewModel.flowGuard").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false to 0)
    fun setFlowGuard(on: Boolean) = viewModelScope.launch { c.settings.setFlowGuard(on) }

    // ---- Phase 5C: life minutes and tomorrow's forecast ----
    val life = lifeMinutesFlow(c).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val forecast = forecastFlow(c).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // ---- Phase 4E: from insight to action, one tap each ----

    /** Apps whose routine notifications are held quietly (an APP rule: Quiet or Mute). */
    val quietApps: StateFlow<Set<String>> = c.repository.observeRules().map { rules ->
        rules.filter { it.scope == com.riyo.app.domain.model.RuleScope.APP &&
            (it.action == com.riyo.app.domain.model.RuleAction.QUIET || it.action == com.riyo.app.domain.model.RuleAction.MUTE) }
            .mapNotNull { it.packageName }.toSet()
    }.storageRead(c, "SrioViewModel.quietApps").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun protectApp(pkg: String, label: String) = viewModelScope.launch {
        c.repository.addRule(com.riyo.app.domain.model.RuleScope.APP, com.riyo.app.domain.model.RuleAction.QUIET, label = label, packageName = pkg,
            origin = com.riyo.app.domain.model.RuleOrigin.LEARNED)
    }
    fun unprotectApp(pkg: String) = viewModelScope.launch { c.repository.clearRulesFor(com.riyo.app.domain.model.RuleScope.APP, packageName = pkg) }

    /** "See which notifications pull you in": turns on timing analysis (timing only, on this phone). */
    fun enableAnalysis() = viewModelScope.launch { c.settings.setBehaviourNotifications(true); c.behaviour.rebuildRollups() }

    /** The weekly question, answered once per week (ISO week). */
    private fun weekKey(): String = java.time.LocalDate.now().let { d ->
        "week:${d.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR)}-${d.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
    }
    val weekAnswered: StateFlow<Boolean> = c.settings.settings.map { weekKey() in it.noticedDeclined }
        .storageRead(c, "SrioViewModel.weekAnswered").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    fun answerWeek() = viewModelScope.launch { c.settings.declineNoticed(weekKey()) }

    fun select(day: LocalDate?) { selected.value = day }

    /** On screen resume: re-check Usage access (it's granted in system Settings) and catch up. */
    fun refresh() = viewModelScope.launch {
        access.value = c.behaviour.hasAccess()
        if (access.value) c.behaviour.collectIfDue(minIntervalMs = 60_000L)   // incremental; at most once a minute
        c.change.refresh()                                                      // finish experiments whose days are over
    }

    /** The last step of setup: the user chose to turn Behaviour measurement on. */
    fun enable() = viewModelScope.launch {
        c.settings.setBehaviourEnabled(true)
        access.value = c.behaviour.hasAccess()
        if (access.value) c.behaviour.collect()
    }

    /** You say what an app is for (null = let Riyo decide again). */
    fun setCategory(pkg: String, category: AttentionCategory?) = viewModelScope.launch { c.settings.setAppCategory(pkg, category?.name) }

    /** "Not now" on a pattern: not offered again for a week. */
    fun notNow(p: BehaviourPattern) = viewModelScope.launch { c.settings.hidePattern(p.key, System.currentTimeMillis() + 7 * 86_400_000L) }
}

/** Settings → Behaviour & privacy. */
class BehaviourSettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<BehaviourSettings> = c.settings.settings.map { it.behaviour }
        .storageRead(c, "BehaviourSettingsViewModel.settings").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BehaviourSettings())
    val access = MutableStateFlow(c.behaviour.hasAccess())

    fun refreshAccess() { access.value = c.behaviour.hasAccess() }
    fun setEnabled(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourEnabled(v); if (v) c.behaviour.collect() }
    fun setPerApp(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourPerApp(v); c.behaviour.collect() }
    fun setHistory(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourHistory(v); c.behaviour.collect() }
    fun setNotifications(v: Boolean) = viewModelScope.launch { c.settings.setBehaviourNotifications(v); c.behaviour.rebuildRollups() }
    fun clearHistory(onDone: () -> Unit) = viewModelScope.launch { c.behaviour.clearHistory(); c.change.clearAll(); onDone() }

    // Phase 3C
    fun setSuggestions(v: Boolean) = viewModelScope.launch { c.settings.setAllowSuggestions(v) }
    fun setAllowHold(v: Boolean) = viewModelScope.launch { c.settings.setAllowHold(v); c.change.refreshHolding() }
    fun setHome(v: Boolean) = viewModelScope.launch { c.settings.setHomeInsights(v) }
    fun setDays(v: Int) = viewModelScope.launch { c.settings.setExperimentDays(v) }
    fun setQuiet(w: Pair<Int, Int>?) = viewModelScope.launch { c.settings.setQuietWindow(w) }
    fun setFocus(w: Pair<Int, Int>?) = viewModelScope.launch { c.settings.setFocusWindow(w) }
    fun resetMemory() = viewModelScope.launch { c.settings.resetMemory() }
}

/**
 * One thread (a person or a conversation in one app): every stored notification in it, newest first.
 * The screen shows times and counts first; message text only after the user chooses to show it.
 */
class ThreadViewModel(private val c: AppContainer, handle: androidx.lifecycle.SavedStateHandle) : ViewModel() {
    val threadId: String = handle.get<String>("tid").orEmpty()

    data class State(
        val loaded: Boolean = false,
        val items: List<RiyoNotification> = emptyList(),
        /** Still open (not handled, dismissed or expired). */
        val active: List<RiyoNotification> = emptyList(),
    ) {
        val lead get() = active.minWithOrNull(compareBy<RiyoNotification> { it.level.ordinal }.thenByDescending { it.postedAt })
    }

    val state: StateFlow<State> = c.repository.observeAll().map { all ->
        val now = System.currentTimeMillis()
        val items = all.filter { com.riyo.app.domain.engine.ThreadResolver.threadId(it) == threadId }.sortedByDescending { it.postedAt }
        State(true, items, items.filter {
            com.riyo.app.domain.engine.AttentionLifecycle.effectiveState(it, now) == com.riyo.app.domain.model.AttentionState.OPEN
        })
    }.storageRead(c, "ThreadViewModel.state").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State())

    // Opening the thread in Riyo is seeing it: with "Clear what you've seen" on, its copies leave the shade.
    init { viewModelScope.launch { runCatching { c.repository.seenInRiyo(state.first { it.loaded }.items.map { it.id }) } } }

    fun handled() = viewModelScope.launch { c.repository.markThreadHandled(state.value.active.map { it.id }) }
    fun notImportant() = viewModelScope.launch {
        val s = state.value
        s.lead?.let { c.repository.markThreadNotImportant(it.id, s.active.map { a -> a.id }) }
    }
}
