package com.riyo.app.ui

import com.riyo.app.domain.behaviour.byNowFromRollups

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyo.app.AppContainer
import com.riyo.app.RiyoApplication
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.LearnedPreference
import com.riyo.app.data.repository.RuleChange
import com.riyo.app.data.repository.NotificationRepository.Companion.DAY
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.DashboardSnapshot
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.SpaceLearning
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.AppRuleState
import com.riyo.app.domain.engine.AppRules
import com.riyo.app.domain.engine.PrioritySuggestion
import com.riyo.app.domain.engine.AttentionProfile
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.engine.SpaceStat
import com.riyo.app.domain.engine.SpaceStats
import com.riyo.app.domain.engine.SpaceThread
import com.riyo.app.domain.engine.SpaceThreads
import com.riyo.app.domain.engine.DecisionTrace
import com.riyo.app.domain.engine.DecisionTracer
import com.riyo.app.domain.model.AttentionLabel
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.engine.EventThread
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.SpaceTreatment
import com.riyo.app.ui.screens.MoveScope
import com.riyo.app.domain.model.SpaceNameCheck
import com.riyo.app.domain.model.SpaceNames
import com.riyo.app.domain.engine.RuleLine
import com.riyo.app.domain.engine.RuleText
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.SpaceIds
import kotlinx.coroutines.flow.Flow
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.engine.LearningCounts
import com.riyo.app.domain.engine.ValidationReport
import com.riyo.app.domain.engine.SpaceSuggestion
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import com.riyo.app.domain.engine.SpaceSummary
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.ShadeReaction
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.ui.components.startOfToday
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.time.LocalTime

private val WhileSubscribed = SharingStarted.WhileSubscribed(5_000)

/** One factory for every screen; nav arguments arrive through SavedStateHandle. */
object RiyoViewModels {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer { HomeViewModel(container()) }
        initializer { SpioViewModel(container()) }
        initializer { SignalViewModel(container()) }
        initializer { LearnedViewModel(container()) }
        initializer { CentreViewModel(container()) }
        initializer { com.riyo.app.ui.dio.centre.RiyoCentreViewModel(container()) }
        initializer { HistoryViewModel(container()) }
        initializer { DiagnosticsViewModel(container()) }
        initializer { ModesViewModel(container()) }
        initializer { ContactsOnlyViewModel(container()) }
        initializer { ProfileViewModel(container()) }
        initializer { SrioViewModel(container()) }
        initializer { ThreadViewModel(container(), createSavedStateHandle()) }
        initializer { BehaviourSettingsViewModel(container()) }
        initializer { SpaceDetailViewModel(container(), createSavedStateHandle()) }
        initializer { NotificationDetailViewModel(container(), createSavedStateHandle()) }
        initializer { LearningViewModel(container()) }
        initializer { AppRulesViewModel(container()) }
        initializer { SettingsViewModel(container()) }
        initializer { WorthItViewModel(container()) }
        initializer { LedgerViewModel(container()) }
        initializer { TrioViewModel(container()) }
        initializer { PeopleViewModel(container()) }
        initializer { RioDatesViewModel(container()) }
        initializer { LioViewModel(container()) }
        initializer { MirrorViewModel(container()) }
        initializer { YourProfileViewModel(container()) }
        // Mio MB-2 (F-04): the Route B screens' view model (MIO Home, both sections, the Detail, the sheets and the forms).
        initializer { com.riyo.app.ui.mio.recurring.RecurringViewModel(container()) }
    }

    /**
     * Rio N-03: People and Add someone get the Rio tab's own view model (its one read point for people and their relationship
     * context, and its one writer), without the Contacts read the Rio tab does when it starts.
     */
    val RioPeople: ViewModelProvider.Factory = viewModelFactory {
        initializer { PeopleViewModel(container(), readsContacts = false) }
    }

    private fun androidx.lifecycle.viewmodel.CreationExtras.container(): AppContainer =
        (this[APPLICATION_KEY] as RiyoApplication).container
}

// ============================================================== Home

/** All Spaces (defaults + the user's custom Spaces), kept current as the user edits them. */
internal fun catalogOf(c: AppContainer): Flow<SpaceCatalog> = c.repository.observeCustomSpaces().map { SpaceCatalog(it) }

/** Emits on each minute, and when a screen comes back, so time-based views (NOW/TODAY, "due tomorrow") stay correct. */
private val minuteTicker = UiClock.ticks()

/** Home's inputs for a Space's coming-up items (snoozes, "Same bill?", KNOWN); Spaces learn nothing, so no model. */
private fun spaceInputs(prefs: com.riyo.app.data.prefs.RiyoSettings, reminders: Map<Long, com.riyo.app.domain.model.Reminder>,
                        rules: List<com.riyo.app.domain.model.Rule>) =
    com.riyo.app.domain.engine.AttentionInputs(reminders, com.riyo.app.domain.engine.AttentionInputs.billLinks(prefs),
        com.riyo.app.domain.engine.AttentionInputs.known(rules))

data class HomeState(
    val loaded: Boolean = false,
    val greeting: String = "",
    val userName: String = "",
    val snapshot: DashboardSnapshot? = null,
    val processingEnabled: Boolean = true,
    /** Erase everything: capture waits for onboarding (Decision 6). */
    val captureLocked: Boolean = false,
    val now: Long = System.currentTimeMillis(),
    val mode: AttentionMode = AttentionMode.NORMAL,
    /** Active reminders and snoozes by notification id. */
    val reminders: Map<Long, Reminder> = emptyMap(),
    val rules: List<Rule> = emptyList(),
    /** Newest stored (non-sample) notification, for the "is Riyo still receiving?" check. */
    val lastCapturedAt: Long? = null,
    /** Show "Tell Riyo who matters" (nothing personalised yet, a few people seen, not dismissed). */
    val showProfilePrompt: Boolean = false,
)

/**
 * Home is the attention dashboard (it absorbed the v0.2 Attention tab): NOW / TODAY / LATER with
 * ✓ handled and "Not important" on every item, then Spaces.
 */
class HomeViewModel(private val c: AppContainer) : ViewModel() {
    /** Phase 5C: time away from the phone today (measured), and tomorrow's forecast. */
    val life = lifeMinutesFlow(c).stateIn(viewModelScope, WhileSubscribed, null)
    val forecast = forecastFlow(c).stateIn(viewModelScope, WhileSubscribed, null)

    /** Phase 3C: an active experiment, only if you chose to see it on Home (off by default). */
    val activeExperiment: StateFlow<com.riyo.app.domain.behaviour.Experiment?> =
        combine(c.settings.settings, c.change.observeExperiments()) { s, e ->
            if (!s.behaviour.homeInsights) null else e.firstOrNull { it.status == com.riyo.app.domain.behaviour.ExperimentStatus.ACTIVE }
        }.storageRead(c, "HomeViewModel.activeExperiment").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    private val extras = combine(c.repository.observeReminders(), c.repository.observeRules(), c.repository.observeLearningRows()) { r, rules, rows ->
        Triple(r, rules, rows.count { it.key.isNotEmpty() && !it.key.startsWith("conv:") })
    }

    val state: StateFlow<HomeState> = combine(c.repository.observeAll(), c.settings.settings, catalogOf(c), minuteTicker, extras) { all, prefs, catalog, now, (reminders, rules, people) ->
        HomeState(
            loaded = true,
            greeting = greeting(),
            userName = prefs.userName,
            snapshot = Dashboard.build(all, now, catalog = catalog, mode = prefs.mode, reminders = reminders,
                billLinks = com.riyo.app.domain.engine.AttentionInputs.billLinks(prefs),
                // DIO V1 (DD-3): KNOWN = saved contact (recognition on) or an explicit rule; computed, never stored.
                known = com.riyo.app.domain.engine.AttentionInputs.known(rules)),
            processingEnabled = prefs.processingEnabled,
            captureLocked = prefs.captureLocked,
            now = now,
            mode = prefs.mode.mode,
            reminders = reminders,
            rules = rules,
            lastCapturedAt = all.filter { !it.isDemo }.maxOfOrNull { it.postedAt },
            showProfilePrompt = !prefs.profilePromptDone && people >= 3 && AttentionProfile.of(rules, 0).isEmpty,
        )
    }.storageRead(c, "HomeViewModel.state").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, HomeState())

    /**
     * Home V3: the typed Attention Command Center state, from the same snapshot (planner, threads, lifecycle)
     * plus the Phase 3 baseline when Behaviour measurement is on and ready. Protection is added by the screen
     * (it depends on Android state the screen observes).
     */
    val ui: StateFlow<HomeUiState> = combine(state, c.repository.observeAll(), c.behaviour.observeDays(60), c.behaviour.observeRollups(60), c.settings.settings) { s, all, days, rollups, prefs ->
        com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames = prefs.hideNames      // Decision 10, before any card is built
        val snap = s.snapshot ?: return@combine HomeUiState()
        val zone = java.time.ZoneId.systemDefault()
        val today = com.riyo.app.domain.behaviour.DailyAggregator.dayOf(s.now, zone)
        val vs = if (!prefs.behaviour.enabled) null else days.firstOrNull { it.day == today }?.let { usage ->
            com.riyo.app.domain.behaviour.Baseline.byNowFromRollups(days, rollups.associateBy { it.day }, today, s.now, zone, usage.screenTimeMs)
        }
        HomeUiModel.build(snap, all, s.now, { t -> com.riyo.app.ui.components.formatTime(t) }, s.greeting, s.userName, s.mode, Protection.ON, vs,
            model = com.riyo.app.domain.engine.AttentionInputs.model(all, s.now, prefs),
            moment = com.riyo.app.domain.engine.Moment(s.mode),
            lastSeenAt = prefs.lastSeenAt, rules = s.rules, declined = prefs.noticedDeclined, zone = zone,
            snoozed = com.riyo.app.domain.engine.AttentionInputs.activeSnoozes(s.reminders, s.now),
            billLinks = com.riyo.app.domain.engine.AttentionInputs.billLinks(prefs)).let { u ->
                // A1 Q1 b: while the "Not now" list can't be read, "Riyo noticed" and the summary offer are held (a declined one must not come back).
                if (prefs.notNowUnreadable) return@let u.copy(noticed = null, digestOffer = null)
                // Offer the calm summary once Riyo has a few days of history, one card at a time, until answered.
                val settled = all.any { s.now - it.postedAt > 2 * 86_400_000L }
                if (prefs.digestEnabled || "digest" in prefs.noticedDeclined || u.noticed != null || !settled) u
                else u.copy(digestOffer = com.riyo.app.domain.engine.DigestTimes.infer(rollups), digestBasisDays = com.riyo.app.domain.engine.DigestTimes.inferredDays(rollups))
            }
    }.storageRead(c, "HomeViewModel.ui").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, HomeUiState())

    /**
     * Life 4A: the one Life Moment Home shows (today, tomorrow, or within a few days), already
     * privacy-applied. Only moments the user chose to remember.
     */
    val lifeMoment: StateFlow<com.riyo.app.domain.people.MomentView?> = combine(c.people.observePeople(), c.people.observeMoments(), minuteTicker,
        c.settings.settings.map { it.hideNames }) { p, m, now, hide ->
        com.riyo.app.domain.people.LifeMoments.forHome(p, m, java.time.LocalDate.now(), now, hideNames = hide)
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "HomeViewModel.lifeMoment").catch { emit(null) }.stateIn(viewModelScope, WhileSubscribed, null)

    /** Habits change slowly: recomputed at most every 30 minutes (usage records, never content). */
    private var habitCache: Pair<Long, List<Pair<com.riyo.app.domain.behaviour.Habit, String>>>? = null
    private suspend fun habits(now: Long, forgotten: Set<String>, usageOn: Boolean): List<Pair<com.riyo.app.domain.behaviour.Habit, String>> {
        if (!usageOn) return emptyList()
        habitCache?.takeIf { now - it.first < 30 * 60_000L }?.let { return it.second.filter { (h, _) -> h.key !in forgotten } }
        val zone = java.time.ZoneId.systemDefault()
        val found = runCatching {
            com.riyo.app.domain.behaviour.Habits.find(c.behaviour.sessions(now - 14 * DAY, now), zone, java.time.LocalDate.now(zone),
                label = { c.apps.label(it) }, forgotten = forgotten, exclude = setOf(c.apps.ownPackage)).map { it to c.apps.label(it.packageName) }
        }.getOrDefault(emptyList())
        habitCache = now to found
        return found
    }

    /** Home's glimpses (Signal, Rhythm, Life today, Your world) and at most one observation. Real data only. */
    val glimpses: StateFlow<com.riyo.app.domain.engine.HomeGlimpsesView?> = combine(
        c.repository.observeAll(), catalogOf(c), minuteTicker, c.settings.settings,
        // S6a: Home reads no open Lio candidates (no question card, no "to confirm" count); only the kept Moments' count.
        combine(c.behaviour.observeDays(1), c.life.observeStates(), c.lio.observeMemories()) { d, l, mem -> listOf(d, l, mem) },
    ) { all, catalog, now, prefs, extra ->
        @Suppress("UNCHECKED_CAST") val days = extra[0] as List<com.riyo.app.domain.behaviour.DayUsage>
        @Suppress("UNCHECKED_CAST") val states = extra[1] as List<com.riyo.app.domain.life.LifeState>
        @Suppress("UNCHECKED_CAST") val lioWeek = (extra[2] as List<com.riyo.app.domain.lio.LioMemory>).count { now - it.start <= 7 * DAY }
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val usageOn = prefs.behaviour.enabled && c.behaviour.hasAccess()
        val day = days.firstOrNull { it.day == today }.takeIf { usageOn }
        val v: com.riyo.app.domain.engine.HomeGlimpsesView? = com.riyo.app.domain.engine.HomeGlimpses.of(all, now, zone,
            spaceOf = { n -> catalog.label(com.riyo.app.domain.engine.SpaceLenses.spaceOf(n, catalog::isActive)) },
            screenTimeMs = day?.screenTimeMs, unlocks = day?.unlocks, lioThisWeek = lioWeek,
            // Contract v4: a Trio state on Home carries its confidence; no state (or not enough data) shows nothing.
            lifeMood = states.firstOrNull { it.day == today }?.takeIf { it.mood != com.riyo.app.domain.life.LifeMood.FORMING && it.confidence != com.riyo.app.domain.behaviour.Confidence.INSUFFICIENT_DATA }
                ?.let { it.mood.label to it.confidence.label },
            habits = habits(now, prefs.forgottenLearning, usageOn))
        v
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "HomeViewModel.glimpses").catch { emit(null) }.stateIn(viewModelScope, WhileSubscribed, null)

    /** How many things Riyo moved out of the shade are still unseen (the bell on Home). */
    val inRiyo: StateFlow<Int> = combine(c.repository.observeAll(), minuteTicker) { all, now -> all.count { com.riyo.app.domain.engine.NotificationCentre.waitingInRiyo(it, now) } }
        .flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "HomeViewModel.inRiyo").faultIsExplicit(c, "HomeViewModel.inRiyo").stateIn(viewModelScope, WhileSubscribed, 0)

    /** The relay is on but nobody is a priority yet: Riyo offers the list once (it never picks for you). */
    val priorityOffer: StateFlow<Boolean> = combine(c.settings.settings, c.repository.observeRules()) { s, rules ->
        s.relayActive && !s.notNowUnreadable && "priority_offer" !in s.noticedDeclined &&
            rules.none { it.action == RuleAction.PRIORITIZE && (it.scope == RuleScope.SENDER || it.scope == RuleScope.CONVERSATION) }
    }.storageRead(c, "HomeViewModel.priorityOffer").catch { emit(false) }.stateIn(viewModelScope, WhileSubscribed, false)

    /** Call / Message / Plan: this occurrence was acted on, so it leaves Home (undo brings it back). */
    fun momentHandled(v: com.riyo.app.domain.people.MomentView) = viewModelScope.launch { c.people.markHandled(v.moment.id, v.date.toString()) }
    fun momentUndo(v: com.riyo.app.domain.people.MomentView) = viewModelScope.launch { c.people.unhandle(v.moment.id) }
    /** Later: on the day, until 6 PM; otherwise until tomorrow morning. */
    fun momentLater(v: com.riyo.app.domain.people.MomentView) = viewModelScope.launch {
        val zone = java.time.ZoneId.systemDefault(); val now = java.time.ZonedDateTime.now(zone)
        val until = if (v.daysUntil == 0L && now.hour < 18) now.withHour(18).withMinute(0) else now.toLocalDate().plusDays(1).atTime(9, 0).atZone(zone)
        c.people.snooze(v.moment.id, until.toInstant().toEpochMilli())
    }

    /** "Remind me" / "Snooze" from a card. Reports whether it was set (false = time passed or resolved). */
    fun remind(id: Long, at: Long, kind: ReminderKind, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        onDone(c.repository.setReminder(id, at, kind))
    }

    fun cancelReminder(id: Long) = viewModelScope.launch { c.repository.cancelReminder(id) }
    fun setPinned(id: Long, pinned: Boolean) = viewModelScope.launch { c.repository.setPinned(id, pinned) }
    fun dismissProfilePrompt() = viewModelScope.launch { c.settings.setProfilePromptDone() }

    /** Home was left: "since you last looked" counts from now. */
    fun markSeen() = viewModelScope.launch {
        // The morning / evening moment is shown once: leaving Home marks it seen.
        ui.value.ritual?.let { c.settings.declineNoticed(it.key) }
        c.settings.setLastSeen(System.currentTimeMillis())
    }

    /** "Riyo noticed": one tap does it (undo = [undoNoticed]); "Not now" means not asked again. */
    fun acceptNoticed(n: com.riyo.app.domain.engine.Noticed) = viewModelScope.launch {
        when (n.kind) {
            com.riyo.app.domain.engine.NoticedKind.ALWAYS_THROUGH -> c.repository.setAttentionFor(
                if (n.isConversation) RuleScope.CONVERSATION else RuleScope.SENDER, n.packageName, n.appName, n.who ?: return@launch, RuleAction.PRIORITIZE)
            com.riyo.app.domain.engine.NoticedKind.HOLD_QUIETLY ->
                c.repository.addRule(RuleScope.APP, RuleAction.QUIET, label = n.appName, packageName = n.packageName, origin = com.riyo.app.domain.model.RuleOrigin.LEARNED)
        }
    }
    fun undoNoticed(n: com.riyo.app.domain.engine.Noticed) = viewModelScope.launch {
        when (n.kind) {
            com.riyo.app.domain.engine.NoticedKind.ALWAYS_THROUGH ->
                c.repository.clearRulesFor(if (n.isConversation) RuleScope.CONVERSATION else RuleScope.SENDER, packageName = n.packageName, sender = n.who)
            com.riyo.app.domain.engine.NoticedKind.HOLD_QUIETLY -> c.repository.clearRulesFor(RuleScope.APP, packageName = n.packageName)
        }
    }
    fun declineNoticed(n: com.riyo.app.domain.engine.Noticed) = viewModelScope.launch { c.settings.declineNoticed(n.key) }
    fun declineNoticedKey(key: String) = viewModelScope.launch { c.settings.declineNoticed(key) }
    /** "Same bill?" answered: remembered (hashed) for alerts with the same signatures. Teaches nothing about importance. */
    fun answerBill(q: com.riyo.app.domain.engine.Obligations.Question, same: Boolean) = viewModelScope.launch { c.settings.linkBills(q.pairKey, same) }

    /** The chat app Riyo would offer to keep in Riyo only (busiest, not yet chosen or declined), when usage access allows it. */
    val riyoOnlyOffer = MutableStateFlow<Pair<String, String>?>(null)

    /**
     * A18: the unobserved interval that holds back every calm claim (open, or 10 minutes or more and ended within 24 h), or
     * null. Never shown: only the calm words depend on it.
     */
    val holdBack: StateFlow<com.riyo.app.domain.engine.BlindPeriod?> = combine(c.visibility.observeHoldBackPeriods(System.currentTimeMillis() - 2 * DAY), minuteTicker) { periods, now ->
        com.riyo.app.domain.engine.Visibility.holdBack(periods, now)
    }.storageRead(c, "HomeViewModel.holdBack").faultIsExplicit(c, "HomeViewModel.holdBack").stateIn(viewModelScope, WhileSubscribed, null)

    /** How many suggestions wait in the Riyo Centre (offers and "Riyo noticed"): they never appear in Home's flow. */
    val suggestionCount: StateFlow<Int> = combine(priorityOffer, riyoOnlyOffer, c.settings.settings, ui) { p, r, s, u ->
        listOf(p, r != null, !s.autoClearNoise && !s.notNowUnreadable && "shade_offer" !in s.noticedDeclined, u.noticed != null, u.noticed == null && u.digestOffer != null, u.billQuestion != null).count { it }
    }.storageRead(c, "HomeViewModel.suggestionCount").faultIsExplicit(c, "HomeViewModel.suggestionCount").stateIn(viewModelScope, WhileSubscribed, 0)

    /**
     * Contract v2.3 #54 (wording approved by name, 5 Dec 2026): the first-day reveal, once, on the first evening. Counts only; the screen applies
     * live coverage ([com.riyo.app.domain.engine.FirstDayReveal.withCoverage]). "Got it" hides it for good.
     */
    val firstDay: StateFlow<com.riyo.app.domain.engine.FirstDayReveal.Card?> = combine(c.repository.observeAll(), c.settings.settings, minuteTicker) { all, prefs, now ->
        val installedAt = runCatching { c.appContext.packageManager.getPackageInfo(c.appContext.packageName, 0).firstInstallTime }.getOrDefault(0L)
        com.riyo.app.domain.engine.FirstDayReveal.of(all, installedAt, now, java.time.ZoneId.systemDefault(), observing = true, dismissed = prefs.noticedDeclined)
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "HomeViewModel.firstDay").catch { emit(null) }.stateIn(viewModelScope, WhileSubscribed, null)

    fun closeFirstDay() = viewModelScope.launch { c.settings.declineNoticed(com.riyo.app.domain.engine.FirstDayReveal.KEY) }

    /**
     * Contract v2.3 #52 (DRAFT wording): Riyo Year. From 20 December to 6 January the year's story, and on days 30 to 36 with Riyo the
     * first 30 days': plain facts only, from the content-free counts and the times of your kept Moments. The screen applies live
     * coverage ([com.riyo.app.domain.engine.RiyoYear.Story.withCoverage]). "Got it" hides it for good.
     */
    val yearStory: StateFlow<com.riyo.app.domain.engine.RiyoYear.Story?> =
        combine(c.yearCounts.state, c.lio.observeMomentTimes(), c.settings.settings, minuteTicker) { counts, moments, prefs, now ->
            val installedAt = runCatching { c.appContext.packageManager.getPackageInfo(c.appContext.packageName, 0).firstInstallTime }.getOrDefault(0L)
            val kept = when (counts) {
                null -> return@combine null
                com.riyo.app.data.repository.YearCounts.State.Unreadable -> null
                com.riyo.app.data.repository.YearCounts.State.Empty -> com.riyo.app.domain.engine.RiyoYear.Counts(null, emptyList())
                is com.riyo.app.data.repository.YearCounts.State.Kept -> counts.counts
            }
            com.riyo.app.domain.engine.RiyoYear.storyNow(kept, moments, installedAt, now, java.time.ZoneId.systemDefault(), prefs.noticedDeclined, observingNow = true)
        }.onStart { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { c.yearCounts.read() } } }
            .flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "HomeViewModel.yearStory").catch { emit(null) }.stateIn(viewModelScope, WhileSubscribed, null)

    fun closeYearStory(key: String) = viewModelScope.launch { c.settings.declineNoticed(key) }

    /** Home's signal line: received, surfaced and kept quietly in the last 24 hours (the same window as Spio). */
    val signal: StateFlow<com.riyo.app.domain.engine.SignalCounts?> = combine(c.repository.observeAll(), catalogOf(c), minuteTicker) { all, catalog, now ->
        com.riyo.app.domain.engine.NotificationSignal.of(all, now - DAY, now) { n -> catalog.label(com.riyo.app.domain.engine.SpaceLenses.spaceOf(n, catalog::isActive)) }
            .takeIf { it.received > 0 }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "HomeViewModel.signal").catch { emit(null) }.stateIn(viewModelScope, WhileSubscribed, null)

    /** Source identity for flow objects that only carry an item id (asks, people waiting): the package is authoritative. */
    val packages: StateFlow<Map<Long, String>> = c.repository.observeAll().map { all -> all.associate { it.id to it.packageName } }
        .flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "HomeViewModel.packages").catch { emit(emptyMap()) }.stateIn(viewModelScope, WhileSubscribed, emptyMap())

    /**
     * Riyo-only apps: catch up on Android's usage records and mark what you already saw in the app.
     * Runs when Home comes back into view (e.g. from WhatsApp); nothing runs in the background for it.
     */
    fun reconcileSeen() = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val s0 = c.settings.current()
            val access = s0.behaviour.enabled && c.behaviour.hasAccess()
            // V4 Amendment A14 (DRAFT): every app is already sent to Riyo unless you turned it off; Riyo never asks again.
            riyoOnlyOffer.value = null
            // Fix 3: an app visit takes that app's items out of the Home flow for every app, not only relayed ones.
            if (!access) return@runCatching
            c.behaviour.collectIfDue(minIntervalMs = 20_000L)
            val now = System.currentTimeMillis()
            c.repository.reconcileSeenInApp(c.behaviour.sessions(now - 2 * 86_400_000L, now), now)
        }
    }
    fun setRiyoOnly(pkg: String, on: Boolean) = viewModelScope.launch {
        c.settings.setRiyoOnly(pkg, on)
        if (on) com.riyo.app.service.RiyoNotificationListener.adopt(pkg)
    }
    /** A14 §2.9: the one-time relay notice was acknowledged: from now on, new notifications are relayed (nothing already on the shade). */
    fun acknowledgeRelayNotice() = viewModelScope.launch { c.settings.acknowledgeRelayNotice() }
    fun enableDigest(hours: List<Int>) = viewModelScope.launch { c.settings.setDigest(true, hours) }
    fun declineDigest() = viewModelScope.launch { c.settings.declineNoticed("digest") }

    /** Prioritize (or stop prioritizing) this item's person, or its group conversation. */
    fun togglePriority(n: RiyoNotification, conversation: Boolean) = viewModelScope.launch {
        val scope = if (conversation) RuleScope.CONVERSATION else RuleScope.SENDER
        val who = (if (conversation) n.conversation?.takeIf { it.isGroup }?.name else n.sender) ?: return@launch
        c.repository.setAttentionFor(scope, n.packageName, n.appName, who, if (isPrioritized(n, conversation)) null else RuleAction.PRIORITIZE)
    }

    fun isPrioritized(n: RiyoNotification, conversation: Boolean): Boolean {
        val scope = if (conversation) RuleScope.CONVERSATION else RuleScope.SENDER
        val who = (if (conversation) n.conversation?.takeIf { it.isGroup }?.name else n.sender) ?: return false
        return state.value.rules.any { it.scope == scope && it.action == RuleAction.PRIORITIZE && it.packageName == n.packageName && it.sender.equals(who, true) }
    }

    /** Switch attention mode (manual only). Changes treatment, never data. */
    fun setMode(mode: AttentionMode, onChanged: (AttentionMode) -> Unit) = viewModelScope.launch {
        if (c.settings.setMode(mode)) {
            c.repository.countModeChange()
            onChanged(mode)
        }
    }

    /** Thread actions: every active notification in the thread, through the normal lifecycle. */
    fun doneThread(t: AttentionThread) = viewModelScope.launch { c.repository.markThreadHandled(t.ids) }
    /** Phase 5B: an open ask is done (handled, through the normal lifecycle; undo reopens). */
    fun doneIds(ids: List<Long>) = viewModelScope.launch { c.repository.markThreadHandled(ids) }
    fun reopenIds(ids: List<Long>) = viewModelScope.launch { c.repository.reopenThread(ids) }
    fun undoThread(t: AttentionThread) = viewModelScope.launch { c.repository.reopenThread(t.ids) }
    fun notImportantThread(t: AttentionThread) = viewModelScope.launch { c.repository.markThreadNotImportant(t.lead.id, t.ids) }
    fun done(id: Long) = viewModelScope.launch { c.repository.markHandled(id) }
    fun undo(id: Long) = viewModelScope.launch { c.repository.reopen(id) }
    fun notImportant(id: Long) = viewModelScope.launch { c.repository.markNotImportant(id) }

    private fun greeting(): String = when (LocalTime.now().hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Hello"
    }
}

// ============================================================== Spaces

class SpioViewModel(private val c: AppContainer) : ViewModel() {
    /** Why the last create was refused, shown in the Create Space dialog. */
    val createProblem = MutableStateFlow<String?>(null)

    /** The volume dial: Always through / Smart / Quiet for one Space (one tap; undo = set it back). */
    fun setVolume(spaceId: String, label: String, v: com.riyo.app.domain.engine.SpaceVolume) = viewModelScope.launch { setSpaceVolume(c, spaceId, label, v) }
    fun declineQuiet(spaceId: String) = viewModelScope.launch { c.settings.declineNoticed("space:$spaceId") }

    /** "+ Create Space" on the Spaces grid: name and icon; the colour is picked from the palette. */
    fun createSpace(name: String, icon: String, onCreated: () -> Unit) = viewModelScope.launch {
        val (check, _) = c.repository.createSpace(name, icon)
        createProblem.value = spaceNameProblem(check)
        if (check is SpaceNameCheck.Ok) onCreated()
    }

    data class State(
        val spaces: List<SpaceSummary> = emptyList(),
        val attentionCount: Int = 0,
        val filteredCount: Int = 0,
        /** Phase 4D: each Space as a lens (headline, pulse, volume), in the order they matter now. */
        val lenses: List<com.riyo.app.domain.engine.SpaceLens> = emptyList(),
        val overview: String = "",
        val loaded: Boolean = false,
        /** The map: each area as a node with its state and real activity, for the chosen period. */
        val period: com.riyo.app.domain.engine.SpioPeriod = com.riyo.app.domain.engine.SpioPeriod.TODAY,
        val nodes: List<com.riyo.app.domain.engine.AreaNode> = emptyList(),
    )

    /** Today or the last 7 days (notifications are kept a week by default, so no 30 days). */
    val period = MutableStateFlow(com.riyo.app.domain.engine.SpioPeriod.TODAY)

    val state: StateFlow<State> = combine(c.repository.observeAll(), catalogOf(c), minuteTicker, c.repository.observeRules(),
        combine(c.settings.settings, period, c.repository.observeReminders()) { p, x, r -> Triple(p, x, r) }) { all, catalog, now, rules, (prefs, per, reminders) ->
        // Today: the same window as Home. 7 days: the week Riyo keeps. History has everything older.
        val live = all.filter { now - it.postedAt <= DAY * per.days }
        val summaries = Dashboard.summarizeSpaces(live, now, catalog = catalog)
        val lenses = com.riyo.app.domain.engine.SpaceLenses.build(summaries, all, rules, now, declined = prefs.noticedDeclined, isActive = catalog::isActive,
            inputs = spaceInputs(prefs, reminders, rules))
        State(
            spaces = summaries, lenses = lenses, overview = com.riyo.app.domain.engine.SpaceLenses.overview(lenses), loaded = true,
            period = per, nodes = com.riyo.app.domain.engine.SpioMap.nodes(lenses, live, per, now, isActive = catalog::isActive),
            attentionCount = live.count { AttentionPlanner.isOpen(it, now) },
            filteredCount = live.count { !it.needsAttention && it.level.isFiltered },
        )
    }.storageRead(c, "SpioViewModel.state").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, State())
}

// ============================================================== History

/** Secondary screen: everything Riyo kept, in any state. The primary product stays Attention on Home. */
class HistoryViewModel(c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(HistoryFilter.ALL)

    data class State(val items: List<RiyoNotification>? = null, val retentionDays: Int = 7, val now: Long = 0)

    val state: StateFlow<State> = combine(c.repository.observeAll(), c.settings.settings, query, filter, minuteTicker) { all, prefs, q, f, now ->
        State(History.select(all, f, q, now), prefs.retentionDays, now)
    }.storageRead(c, "HistoryViewModel.state").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, State())
}

// ============================================================== Custom Spaces (managed from the Spaces tab)

/** User-facing reason a Space name was refused, or null when it is fine. */
fun spaceNameProblem(check: SpaceNameCheck): String? = when (check) {
    is SpaceNameCheck.Ok -> null
    SpaceNameCheck.Blank -> "Give the area a name."
    SpaceNameCheck.TooLong -> "Keep it under ${SpaceNames.MAX_LENGTH} characters."
    is SpaceNameCheck.SameAsDefault -> "${check.space.label} is already one of Riyo's areas. Move things there instead."
    is SpaceNameCheck.SameAsCustom -> "You already have an area called ${check.space.name}."
}

// ============================================================== Diagnostics (developer)

class DiagnosticsViewModel(c: AppContainer) : ViewModel() {
    /** Completeness (F2): failed attempts to save a notification today (attempts, not notifications). */
    val failedSaveAttempts: StateFlow<Int> = c.settings.observeFailedSaveAttempts().storageRead(c, "DiagnosticsViewModel.failedSaveAttempts").catch { emit(0) }.stateIn(viewModelScope, WhileSubscribed, 0)

    /** Lio: candidates by state and memories, counts only. */
    val lio: StateFlow<Map<String, Int>> = kotlinx.coroutines.flow.flow { emit(c.lio.counts()) }.storageRead(c, "DiagnosticsViewModel.lio").catch { emit(emptyMap()) }.stateIn(viewModelScope, WhileSubscribed, emptyMap())

    /** Phase 2A: the evidence layer as counts, coverage durations per day and link states (PHASE2A_PLAN §9 "Explain"). */
    val evidence: StateFlow<com.riyo.app.data.repository.EvidenceRepository.Diagnostics?> =
        kotlinx.coroutines.flow.flow { emit(if (c.storageProblem == null) c.evidence.diagnostics() else null) }.storageRead(c, "DiagnosticsViewModel.evidence").catch { emit(null) }
            .stateIn(viewModelScope, WhileSubscribed, null)

    /** Life 4A: people and moments as counts only. */
    val people: StateFlow<List<Pair<String, Int>>> = combine(c.people.observePeople(), c.people.observeMoments()) { p, m -> com.riyo.app.domain.people.LifeMoments.diagnostics(p, m) }
        .storageRead(c, "DiagnosticsViewModel.people").stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** Phase 3C: goals and experiments as numbers only. */
    val change: StateFlow<Pair<List<com.riyo.app.domain.behaviour.Experiment>, List<com.riyo.app.domain.behaviour.Goal>>> =
        combine(c.change.observeExperiments(), c.change.observeGoals()) { e, g -> e to g }.storageRead(c, "DiagnosticsViewModel.change").stateIn(viewModelScope, WhileSubscribed, emptyList<com.riyo.app.domain.behaviour.Experiment>() to emptyList())

    /** Phase 3B: the latest measured day, as counts (null when Behaviour is off or nothing is measured yet). */
    val behaviour: StateFlow<Pair<com.riyo.app.domain.behaviour.DayUsage, com.riyo.app.domain.behaviour.DayRollup?>?> =
        combine(c.behaviour.observeDays(1), c.behaviour.observeRollups(1)) { d, r -> d.firstOrNull()?.let { it to r.firstOrNull()?.takeIf { x -> x.day == it.day } } }
            .storageRead(c, "DiagnosticsViewModel.behaviour").stateIn(viewModelScope, WhileSubscribed, null)

    val report: StateFlow<ValidationReport?> =
        combine(
            c.repository.observeAll(), c.repository.observeStats(), c.settings.settings, minuteTicker,
            combine(c.repository.observeRules(), c.repository.observeLearningRows(), c.repository.observeReminders()) { rules, rows, reminders ->
                Triple(LearningCounts.of(rules, rows), rules, reminders)
            },
        ) { all, stats, prefs, now, (learning, rules, reminders) ->
            // Home's inputs, so NOW / TODAY / LATER here are the counts Home plans.
            ValidationMetrics.compute(all, stats, now, mode = prefs.mode, learning = learning,
                inputs = com.riyo.app.domain.engine.AttentionInputs.of(all, now, prefs, reminders, rules))
        }.storageRead(c, "DiagnosticsViewModel.report").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)
}

// ============================================================== Attention & modes (Settings)

/** Explains each mode and lets the user adjust how a mode treats each Space. The selector lives on Home. */
class ModesViewModel(private val c: AppContainer) : ViewModel() {
    data class State(val current: ModeContext = ModeContext.NORMAL, val catalog: SpaceCatalog = SpaceCatalog.EMPTY)

    val state: StateFlow<State> = combine(c.settings.settings, catalogOf(c)) { prefs, catalog -> State(prefs.mode, catalog) }
        .storageRead(c, "ModesViewModel.state").stateIn(viewModelScope, WhileSubscribed, State())

    fun setTreatment(mode: AttentionMode, spaceId: String, treatment: SpaceTreatment) = viewModelScope.launch {
        c.settings.setSpaceTreatment(mode, spaceId, treatment)
    }

    /** Switch the current mode (Settings is where modes are chosen; Home offers Focus / Wind down in context). */
    fun switchTo(mode: AttentionMode) = viewModelScope.launch { if (c.settings.setMode(mode)) c.repository.countModeChange() }

    fun resetMode(mode: AttentionMode) = viewModelScope.launch {
        (Category.entries.map { it.name } + state.value.catalog.custom.map { it.id }).forEach { c.settings.setSpaceTreatment(mode, it, null) }
    }
}

// ============================================================== Your attention profile

data class PersonChoice(val packageName: String, val appName: String, val name: String, val prioritized: Boolean)
data class AppChoice(val packageName: String, val appName: String, val attention: AppAttention, val spaceId: String?, val collect: Boolean)

/** What you have told Riyo, and a quick way to say who and which apps matter. Nothing here is volume statistics. */
class ProfileViewModel(private val c: AppContainer) : ViewModel() {
    data class State(
        val profile: AttentionProfile = AttentionProfile.of(emptyList(), 0),
        val people: List<PersonChoice> = emptyList(),
        val apps: List<AppChoice> = emptyList(),
    )

    val state: StateFlow<State> = combine(
        c.repository.observeRules(), c.repository.observeLearningRows(), c.repository.observePrioritySuggestions(), c.repository.observeAll(),
    ) { rules, rows, suggestions, all ->
        val prioritizedPeople = rules.filter { it.scope == RuleScope.SENDER && it.action == RuleAction.PRIORITIZE }
            .map { it.packageName to it.sender?.lowercase() }.toSet()
        // People Riyo has seen (from learning rows, which hold names and counts only), most frequent first.
        val people = rows.filter { it.key.isNotEmpty() && !it.key.startsWith("conv:") }
            .sortedByDescending { it.snapshot.posted }
            .take(15)
            .map { PersonChoice(it.packageName, it.appName, it.key, (it.packageName to it.key.lowercase()) in prioritizedPeople) }
        val apps = all.filter { !it.isDemo }.groupBy { it.packageName }.entries
            .sortedByDescending { it.value.size }
            .take(12)
            .map { (pkg, list) ->
                val s = AppRules.stateFor(pkg, rules)
                AppChoice(pkg, list.first().appName, s.attention, s.spaceId, s.collect)
            }
        State(AttentionProfile.of(rules, suggestions.size), people, apps)
    }.storageRead(c, "ProfileViewModel.state").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, State())

    fun togglePerson(p: PersonChoice) = viewModelScope.launch {
        c.repository.setAttentionFor(RuleScope.SENDER, p.packageName, p.appName, p.name, if (p.prioritized) null else RuleAction.PRIORITIZE)
    }

    /** Priority ↔ Normal for an app, keeping its Space and collection choice as they are. */
    fun toggleApp(a: AppChoice) = viewModelScope.launch {
        val next = if (a.attention == AppAttention.PRIORITY) AppAttention.NORMAL else AppAttention.PRIORITY
        c.repository.applyAppRule(a.packageName, a.appName, a.spaceId, next, a.collect)
    }
}

// ============================================================== Space detail

/** A Space's overview: counts and threads (see [SpaceThreads]). */
data class SpaceOverview(
    val total: Int,
    val open: Int,
    val stats: List<SpaceStat>,
    val attention: List<SpaceThread>,
    val activity: List<SpaceThread>,
)

enum class ListFilter(val label: String) { ALL("All"), IMPORTANT("Important"), UNREAD("Unread"), FILTERED("Filtered"), HANDLED("Handled") }

/** Route key: a Category name, or one of the virtual views below. */
object VirtualCategory {
    const val IMPORTANT = "IMPORTANT"
    const val FILTERED = "FILTERED"
    const val ALL = "ALL"
}

/** Phase 4D: one Space's volume, through the existing Space rules (Prioritize / Quiet / none). */
suspend fun setSpaceVolume(c: AppContainer, spaceId: String, label: String, v: com.riyo.app.domain.engine.SpaceVolume) {
    c.repository.clearRulesFor(RuleScope.CATEGORY, spaceId = spaceId)
    when (v) {
        com.riyo.app.domain.engine.SpaceVolume.ALWAYS -> c.repository.addRule(RuleScope.CATEGORY, RuleAction.PRIORITIZE, label = label, spaceId = spaceId)
        com.riyo.app.domain.engine.SpaceVolume.QUIET -> c.repository.addRule(RuleScope.CATEGORY, RuleAction.QUIET, label = label, spaceId = spaceId)
        com.riyo.app.domain.engine.SpaceVolume.SMART -> {}
    }
}

class SpaceDetailViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    val key: String = handle.get<String>("key") ?: VirtualCategory.ALL
    val category: Category? = Category.entries.firstOrNull { it.name == key }
    /** True for a real Space (default or custom), false for the virtual lists. */
    val isSpace: Boolean = category != null || SpaceIds.isCustom(key)

    /** Title updates if a custom Space is renamed while open. */
    val title: StateFlow<String> = catalogOf(c).map { catalog ->
        when (key) {
            VirtualCategory.IMPORTANT -> "Important"
            VirtualCategory.FILTERED -> "Low priority & filtered"
            VirtualCategory.ALL -> "Everything"
            else -> catalog.label(key)
        }
    }.storageRead(c, "SpaceDetailViewModel.title").stateIn(viewModelScope, SharingStarted.Eagerly, if (SpaceIds.isCustom(key)) "" else (category?.label ?: ""))

    val customSpace: StateFlow<CustomSpace?> = catalogOf(c).map { it.custom(key) }.storageRead(c, "SpaceDetailViewModel.customSpace").stateIn(viewModelScope, WhileSubscribed, null)

    /** Position among custom Spaces, for enabling Move earlier / later. */
    val customPosition: StateFlow<Pair<Int, Int>?> = catalogOf(c).map { cat ->
        cat.custom.indexOfFirst { it.id == key }.takeIf { it >= 0 }?.let { it to cat.custom.size }
    }.storageRead(c, "SpaceDetailViewModel.customPosition").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    // ---- managing a custom Space from its own screen (default Spaces can't be changed) ----
    val editProblem = MutableStateFlow<String?>(null)

    fun renameSpace(name: String, icon: String, onDone: () -> Unit) = viewModelScope.launch {
        val space = customSpace.value ?: return@launch
        val check = c.repository.renameSpace(space.id, name)
        editProblem.value = spaceNameProblem(check)
        if (check is SpaceNameCheck.Ok) {
            c.repository.setSpaceAppearance(space.id, icon, space.accent)
            onDone()
        }
    }

    fun moveSpace(delta: Int) = viewModelScope.launch { if (SpaceIds.isCustom(key)) c.repository.moveSpace(key, delta) }

    /** Delete this custom Space. Notifications and History stay; items return to where Riyo would put them. */
    fun deleteSpace(onDone: () -> Unit) = viewModelScope.launch {
        if (SpaceIds.isCustom(key)) {
            c.repository.deleteSpace(key)
            onDone()
        }
    }

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(ListFilter.ALL)

    /**
     * The Space as activity: counts, then THREADS (a conversation, an event, or an app's notifications)
     * split into those needing attention and the rest. Messages appear only when a thread is opened.
     */
    /** Phase 4D: this Space's lens (headline, pulse, volume, quiet suggestion). */
    val lens: StateFlow<com.riyo.app.domain.engine.SpaceLens?> = combine(c.repository.observeAll(), catalogOf(c), c.repository.observeRules(), c.settings.settings,
        c.repository.observeReminders()) { all, catalog, rules, prefs, reminders ->
        if (!isSpace) return@combine null
        val now = System.currentTimeMillis()
        val summaries = Dashboard.summarizeSpaces(all.filter { now - it.postedAt <= 24 * 3_600_000L }, now, catalog = catalog)
        com.riyo.app.domain.engine.SpaceLenses.build(summaries, all, rules, now, declined = prefs.noticedDeclined, isActive = catalog::isActive,
            inputs = spaceInputs(prefs, reminders, rules)).firstOrNull { it.id == key }
    }.storageRead(c, "SpaceDetailViewModel.lens").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    fun setVolume(v: com.riyo.app.domain.engine.SpaceVolume) = viewModelScope.launch { setSpaceVolume(c, key, title.value, v) }
    fun declineQuiet() = viewModelScope.launch { c.settings.declineNoticed("space:$key") }

    val overview: StateFlow<SpaceOverview?> = c.repository.observeAll().map { all ->
        val now = System.currentTimeMillis()
        val scoped = all.filter { inScope(it) }
        val openIds = AttentionPlanner.openIds(all, now)
        val threads = EventThreads.link(all)
        val groups = SpaceThreads.group(scoped, openIds, threads)
        SpaceOverview(
            total = scoped.size,
            open = scoped.count { it.id in openIds },
            stats = SpaceStats.of(category, scoped, threads, max = 3),
            attention = groups.filter { it.open > 0 },
            activity = groups.filter { it.open == 0 },
        )
    }.storageRead(c, "SpaceDetailViewModel.overview").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    val items: StateFlow<List<RiyoNotification>?> =
        combine(c.repository.observeAll(), query, filter) { all, q, f ->
            all.asSequence()
                .filter { inScope(it) }
                .filter {
                    when (f) {
                        ListFilter.HANDLED -> it.state == AttentionState.HANDLED || it.state == AttentionState.DISMISSED
                        ListFilter.IMPORTANT -> it.needsAttention
                        ListFilter.UNREAD -> !it.isRead
                        ListFilter.FILTERED -> it.level.isFiltered && !it.isPinned
                        else -> true
                    }
                }
                .filter { q.isBlank() || listOf(it.title, it.text, it.appName, it.sender.orEmpty()).any { s -> s.contains(q, ignoreCase = true) } }
                .toList()
        }.storageRead(c, "SpaceDetailViewModel.items").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    /** A filter chip without a search: the matching notifications as THREADS again, never a flat message list. */
    val filteredThreads: StateFlow<List<SpaceThread>?> =
        combine(c.repository.observeAll(), items, query) { all, list, q ->
            if (list == null || q.isNotBlank()) null
            else SpaceThreads.group(list, AttentionPlanner.openIds(all, System.currentTimeMillis()), EventThreads.link(all))
        }.storageRead(c, "SpaceDetailViewModel.filteredThreads").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    val categoryMuted: StateFlow<Boolean> = c.repository.observeRules().map { rules ->
        isSpace && rules.any { it.scope == RuleScope.CATEGORY && it.spaceKey == key && it.action == RuleAction.MUTE }
    }.storageRead(c, "SpaceDetailViewModel.categoryMuted").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, false)

    /** Items that live in this Space (effective Space), or the virtual list's items. */
    private fun inScope(n: RiyoNotification) = when (key) {
        VirtualCategory.IMPORTANT -> n.needsAttention
        VirtualCategory.FILTERED -> n.level.isFiltered && !n.isPinned
        VirtualCategory.ALL -> true
        else -> n.spaceId == key
    }

    fun toggleCategoryMute() = viewModelScope.launch {
        if (!isSpace) return@launch
        if (categoryMuted.value) c.repository.clearRulesFor(RuleScope.CATEGORY, spaceId = key)
        else c.repository.addRule(RuleScope.CATEGORY, RuleAction.MUTE, label = title.value, spaceId = key)
    }

    fun setPinned(id: Long, pinned: Boolean) = viewModelScope.launch { c.repository.setPinned(id, pinned) }
    fun notImportant(id: Long) = viewModelScope.launch { c.repository.markNotImportant(id) }
    fun setHandled(id: Long, handled: Boolean) = viewModelScope.launch {
        if (handled) c.repository.markHandled(id) else c.repository.reopen(id)
    }
    fun delete(id: Long) = viewModelScope.launch { c.repository.delete(id) }
    fun moveToSpace(id: Long, targetId: String, scope: MoveScope) = viewModelScope.launch {
        c.repository.moveToSpace(id, targetId, always = scope != MoveScope.THIS_ONLY, forSender = scope == MoveScope.SENDER)
    }

    val catalog: StateFlow<SpaceCatalog> = catalogOf(c).storageRead(c, "SpaceDetailViewModel.catalog").stateIn(viewModelScope, WhileSubscribed, SpaceCatalog.EMPTY)

    fun muteApp(n: RiyoNotification) = viewModelScope.launch {
        c.repository.addRule(RuleScope.APP, RuleAction.MUTE, label = n.appName, packageName = n.packageName)
    }

    fun prioritizeSender(n: RiyoNotification) = viewModelScope.launch {
        val sender = n.sender ?: return@launch
        c.repository.addRule(RuleScope.SENDER, RuleAction.PRIORITIZE, label = "$sender (${n.appName})", packageName = n.packageName, sender = sender)
    }
}

// ============================================================== Notification detail

data class RuleState(
    val appPrioritized: Boolean = false,
    val appMuted: Boolean = false,
    val senderPrioritized: Boolean = false,
    val senderMuted: Boolean = false,
    /** DIO V1: the user marked this sender "not a person" (a business or service). */
    val senderNotAPerson: Boolean = false,
    val typeIgnored: Boolean = false,
    val conversationPrioritized: Boolean = false,
    val conversationMuted: Boolean = false,
)

class NotificationDetailViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val id: Long = handle.get<Long>("id") ?: -1L

    // You opened it in Riyo: with "Clear what you've seen" on, the phone's copy can go.
    init { viewModelScope.launch { runCatching { c.repository.seenInRiyo(listOf(id)) } } }

    /** Invariant 8: the user's own choices behind a learned ranking, or null. */
    val learningEvidence: StateFlow<String?> = kotlinx.coroutines.flow.flow { emit(c.repository.learningEvidence(id)) }
        // A storage failure is the explicit state, never a missing "why"; any other failure keeps today's null (was runCatching).
        .storageRead(c, "NotificationDetailViewModel.learningEvidence").catch { emit(null) }
        .stateIn(viewModelScope, WhileSubscribed, null)

    val notification: StateFlow<RiyoNotification?> =
        c.repository.observeNotification(id).storageRead(c, "NotificationDetailViewModel.notification").stateIn(viewModelScope, WhileSubscribed, null)

    val rules: StateFlow<RuleState> = combine(notification, c.repository.observeRules()) { n, rules ->
        if (n == null) return@combine RuleState()
        fun has(scope: RuleScope, action: RuleAction, pred: (Rule) -> Boolean) =
            rules.any { it.scope == scope && it.action == action && pred(it) }
        RuleState(
            appPrioritized = has(RuleScope.APP, RuleAction.PRIORITIZE) { it.packageName == n.packageName },
            appMuted = has(RuleScope.APP, RuleAction.MUTE) { it.packageName == n.packageName },
            senderPrioritized = n.sender != null && has(RuleScope.SENDER, RuleAction.PRIORITIZE) {
                it.packageName == n.packageName && it.sender.equals(n.sender, true)
            },
            senderMuted = n.sender != null && has(RuleScope.SENDER, RuleAction.MUTE) {
                it.packageName == n.packageName && it.sender.equals(n.sender, true)
            },
            senderNotAPerson = n.sender != null && has(RuleScope.SENDER, RuleAction.NOT_A_PERSON) {
                it.packageName == n.packageName && it.sender.equals(n.sender, true)
            },
            typeIgnored = has(RuleScope.APP_CATEGORY, RuleAction.MUTE) {
                it.packageName == n.packageName && it.spaceKey == n.spaceId
            },
            conversationPrioritized = conversationRule(n, rules, RuleAction.PRIORITIZE),
            conversationMuted = conversationRule(n, rules, RuleAction.MUTE),
        )
    }.storageRead(c, "NotificationDetailViewModel.rules").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, RuleState())

    private fun conversationRule(n: RiyoNotification, rules: List<Rule>, action: RuleAction): Boolean {
        val conv = n.conversation?.takeIf { it.isGroup } ?: return false
        return rules.any { it.scope == RuleScope.CONVERSATION && it.action == action && it.packageName == n.packageName && it.sender.equals(conv.name, true) }
    }

    /** Prioritize (or with [action] = MUTE, ignore) this group conversation; tapping again removes it. */
    fun toggleConversation(action: RuleAction = RuleAction.PRIORITIZE) = viewModelScope.launch {
        val n = notification.value ?: return@launch
        val conv = n.conversation?.takeIf { it.isGroup } ?: return@launch
        val active = if (action == RuleAction.MUTE) rules.value.conversationMuted else rules.value.conversationPrioritized
        c.repository.setAttentionFor(RuleScope.CONVERSATION, n.packageName, n.appName, conv.name, if (active) null else action)
    }

    /** The real-world event this notification belongs to, when it has more than one update. */
    val thread: StateFlow<EventThread?> = combine(notification, c.repository.observeAll()) { n, all ->
        n?.let { EventThreads.link(all)[it.id] }?.takeIf { it.updates > 1 }
    }.storageRead(c, "NotificationDetailViewModel.thread").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    /** "Why was / wasn't this shown?": the decision chain and which rule won (developer Details). */
    val trace: StateFlow<DecisionTrace?> = combine(notification, c.repository.observeAll(), c.repository.observeRules(), c.settings.settings,
        c.repository.observeReminders()) { n, all, rules, prefs, reminders ->
        n?.let {
            val items = if (all.any { a -> a.id == it.id }) all else all + it
            val now = System.currentTimeMillis()
            // The same inputs as Home, so "why" explains where Home actually put it.
            DecisionTracer.trace(it, items, rules, now, mode = prefs.mode,
                inputs = com.riyo.app.domain.engine.AttentionInputs.of(items, now, prefs, reminders, rules))
        }
    }.storageRead(c, "NotificationDetailViewModel.trace").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    /** Your reminder or snooze on this item, if any. */
    val reminder: StateFlow<Reminder?> = c.repository.observeReminders().map { it[id] }.storageRead(c, "NotificationDetailViewModel.reminder").stateIn(viewModelScope, WhileSubscribed, null)

    fun remind(at: Long, kind: ReminderKind, onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(c.repository.setReminder(id, at, kind)) }
    fun cancelReminder() = viewModelScope.launch { c.repository.cancelReminder(id) }

    /** Your label for the accuracy check; tapping the current one clears it. */
    fun label(l: AttentionLabel) = viewModelScope.launch {
        c.repository.setExpectedLabel(id, if (notification.value?.expectedLabel == l) null else l)
    }

    /** The "treat as important?" question for this item's person or conversation, if Riyo has one. */
    val prioritySuggestion: StateFlow<PrioritySuggestion?> = combine(notification, c.repository.observePrioritySuggestions()) { n, list ->
        if (n == null) null
        else list.firstOrNull { s ->
            s.packageName == n.packageName && (
                (s.isConversation && n.conversation?.takeIf { it.isGroup }?.name.equals(s.name, true)) ||
                    (!s.isConversation && n.sender.equals(s.name, true))
                )
        }
    }.storageRead(c, "NotificationDetailViewModel.prioritySuggestion").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    fun acceptPrioritySuggestion(s: PrioritySuggestion) = viewModelScope.launch { c.repository.acceptPrioritySuggestion(s) }
    fun declinePrioritySuggestion(s: PrioritySuggestion) = viewModelScope.launch { c.repository.declinePrioritySuggestion(s) }

    init {
        viewModelScope.launch { c.repository.markOpened(id) }
    }

    fun feedback(value: Int) = viewModelScope.launch {
        val current = notification.value?.feedback ?: 0
        c.repository.setFeedback(id, if (current == value) 0 else value)
    }

    fun setPinned(pinned: Boolean) = viewModelScope.launch { c.repository.setPinned(id, pinned) }
    fun notImportant() = viewModelScope.launch { c.repository.markNotImportant(id) }
    fun setHandled(handled: Boolean) = viewModelScope.launch {
        if (handled) c.repository.markHandled(id) else c.repository.reopen(id)
    }
    fun delete() = viewModelScope.launch { c.repository.delete(id) }

    /** Move to Space (default or custom): this item only, or "always" for its app. The classifier never changes. */
    fun moveToSpace(targetId: String, scope: MoveScope) = viewModelScope.launch {
        c.repository.moveToSpace(id, targetId, always = scope != MoveScope.THIS_ONLY, forSender = scope == MoveScope.SENDER)
    }

    val catalog: StateFlow<SpaceCatalog> = catalogOf(c).storageRead(c, "NotificationDetailViewModel.catalog").stateIn(viewModelScope, WhileSubscribed, SpaceCatalog.EMPTY)

    /** The Space rule that applies to this item (sender rule first, then app rule), if any. */
    val spaceRule: StateFlow<Rule?> = combine(notification, c.repository.observeRules()) { n, rules ->
        if (n == null) null
        else rules.filter { it.action == RuleAction.MOVE_TO_SPACE && it.matchesSource(n.packageName, n.sender) }
            .maxWithOrNull(compareBy<Rule> { it.specificity }.thenBy { it.createdAt })
    }.storageRead(c, "NotificationDetailViewModel.spaceRule").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    fun clearSpaceRule() = viewModelScope.launch {
        notification.value?.let { c.repository.clearSpaceRule(it.packageName, null) }
    }

    /** "You've moved Naukri to Personal 3 times. Always put it there?" (never applied without a yes). */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val spaceSuggestion: StateFlow<SpaceSuggestion?> = notification
        .flatMapLatest { n -> if (n == null) flowOf(emptyList()) else c.repository.observeCorrections(n.packageName) }
        .combine(combine(spaceRule, catalog) { r, cat -> r to cat }) { corrections, (rule, cat) ->
            // Only the app-level rule competes with an app-level suggestion.
            SpaceLearning.suggestFor(corrections, rule?.takeIf { it.scope == RuleScope.APP }, cat)
        }
        .storageRead(c, "NotificationDetailViewModel.spaceSuggestion").stateIn(viewModelScope, WhileSubscribed, null)

    fun acceptSuggestion(s: SpaceSuggestion) = viewModelScope.launch { c.repository.acceptSpaceSuggestion(s.packageName, s.appName, s.toSpaceId) }
    fun declineSuggestion(s: SpaceSuggestion) = viewModelScope.launch { c.repository.declineSpaceSuggestion(s.packageName, s.toSpaceId) }

    fun toggleApp(action: RuleAction) = viewModelScope.launch {
        val n = notification.value ?: return@launch
        val active = if (action == RuleAction.MUTE) rules.value.appMuted else rules.value.appPrioritized
        if (active) c.repository.clearRulesFor(RuleScope.APP, packageName = n.packageName)
        else c.repository.addRule(RuleScope.APP, action, label = n.appName, packageName = n.packageName)
    }

    fun toggleSender(action: RuleAction) = viewModelScope.launch {
        val n = notification.value ?: return@launch
        val sender = n.sender ?: return@launch
        // DIO V1: "Not a person" is orthogonal to attention rules; it is added or removed on its own (undo in Rules as usual).
        if (action == RuleAction.NOT_A_PERSON) {
            if (rules.value.senderNotAPerson) c.repository.removeRulesFor(RuleScope.SENDER, RuleAction.NOT_A_PERSON, n.packageName, sender)
            else c.repository.addRule(RuleScope.SENDER, action, label = "$sender (${n.appName})", packageName = n.packageName, sender = sender)
            return@launch
        }
        val active = if (action == RuleAction.MUTE) rules.value.senderMuted else rules.value.senderPrioritized
        if (active) c.repository.clearRulesFor(RuleScope.SENDER, packageName = n.packageName, sender = sender)
        else c.repository.addRule(RuleScope.SENDER, action, label = "$sender (${n.appName})", packageName = n.packageName, sender = sender)
    }

    fun toggleIgnoreType() = viewModelScope.launch {
        val n = notification.value ?: return@launch
        if (rules.value.typeIgnored) c.repository.clearRulesFor(RuleScope.APP_CATEGORY, packageName = n.packageName, spaceId = n.spaceId)
        else c.repository.addRule(
            RuleScope.APP_CATEGORY, RuleAction.MUTE, label = "${catalog.value.label(n.spaceId)} from ${n.appName}",
            packageName = n.packageName, spaceId = n.spaceId,
        )
    }
}

// ============================================================== Learning & rules

class LearningViewModel(private val c: AppContainer) : ViewModel() {
    val catalog: StateFlow<SpaceCatalog> = catalogOf(c).storageRead(c, "LearningViewModel.catalog").stateIn(viewModelScope, WhileSubscribed, SpaceCatalog.EMPTY)

    val learned: StateFlow<List<LearnedPreference>> = c.repository.observeLearned()
        .map { list -> list.filter { it.adjustment != 0 || it.snapshot.useful + it.snapshot.notUseful > 0 }.sortedByDescending { kotlin.math.abs(it.adjustment) } }
        .storageRead(c, "LearningViewModel.learned").stateIn(viewModelScope, WhileSubscribed, emptyList())

    val rules: StateFlow<List<Rule>> = c.repository.observeRules().storageRead(c, "LearningViewModel.rules").stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Your rules": what the user told Riyo, each as a plain sentence (privacy rules live in App rules). */
    val ruleLines: StateFlow<List<Pair<Rule, RuleLine>>> = combine(c.repository.observeRules(), catalogOf(c)) { rules, catalog ->
        rules.filter { it.action != RuleAction.EXCLUDE }.map { it to RuleText.describe(it, catalog) }.sortedBy { it.second.group.ordinal }
    }.storageRead(c, "LearningViewModel.ruleLines").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Learned patterns" from Move to Space, before (or without) any rule. */
    val movePatterns: StateFlow<List<String>> = combine(c.repository.observeAllCorrections(), catalogOf(c)) { corrections, catalog ->
        SpaceLearning.patterns(corrections, catalog)
    }.storageRead(c, "LearningViewModel.movePatterns").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Suggestions": only these can turn a pattern into a rule, and only with Always do this. */
    val suggestions: StateFlow<List<SpaceSuggestion>> =
        combine(c.repository.observeAllCorrections(), c.repository.observeRules(), catalogOf(c)) { corrections, rules, catalog ->
            SpaceLearning.suggestionsForAll(corrections, rules, catalog)
        }.storageRead(c, "LearningViewModel.suggestions").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Treat Sales Team as important?" for people and conversations the user keeps acting on. */
    val prioritySuggestions: StateFlow<List<PrioritySuggestion>> =
        c.repository.observePrioritySuggestions().storageRead(c, "LearningViewModel.prioritySuggestions").stateIn(viewModelScope, WhileSubscribed, emptyList())

    fun acceptPriority(s: PrioritySuggestion) = viewModelScope.launch { c.repository.acceptPrioritySuggestion(s) }
    fun declinePriority(s: PrioritySuggestion) = viewModelScope.launch { c.repository.declinePrioritySuggestion(s) }

    fun accept(s: SpaceSuggestion) = viewModelScope.launch { c.repository.acceptSpaceSuggestion(s.packageName, s.appName, s.toSpaceId) }
    fun decline(s: SpaceSuggestion) = viewModelScope.launch { c.repository.declineSpaceSuggestion(s.packageName, s.toSpaceId) }

    /** Recent changes to your rules, newest first, each with Undo. */
    val ruleChanges: StateFlow<List<RuleChange>> = c.repository.observeRuleChanges().storageRead(c, "LearningViewModel.ruleChanges").stateIn(viewModelScope, WhileSubscribed, emptyList())
    fun undo(change: RuleChange) = viewModelScope.launch { c.repository.undoRuleChange(change.id) }

    fun removeRule(id: Long) = viewModelScope.launch { c.repository.removeRule(id) }
    /** Decision 6, Reset learning: derived intelligence only (learned counts, corrections, declined / forgotten keys, relevance). */
    fun resetLearning() = viewModelScope.launch { c.settings.resetLearningKeys(); c.repository.resetLearning() }
}

/** One app on the App rules screen: its Space, attention and collection, in one place. */
data class AppRow(
    val packageName: String,
    val appName: String,
    val count: Int,
    val filtered: Int,
    val state: AppRuleState,
    /** "Always in Shopping · Prioritized", "Not collected", "Riyo decides". */
    val summary: String,
)

class AppRulesViewModel(private val c: AppContainer) : ViewModel() {
    val catalog: StateFlow<SpaceCatalog> = catalogOf(c).storageRead(c, "AppRulesViewModel.catalog").stateIn(viewModelScope, WhileSubscribed, SpaceCatalog.EMPTY)

    /** Search box text (app name or package). Declared before [apps], which reads it. */
    val query = MutableStateFlow("")

    val apps: StateFlow<List<AppRow>?> = combine(c.repository.observeAll(), c.repository.observeRules(), catalogOf(c)) { all, rules, catalog ->
        val byPkg = all.groupBy { it.packageName }
        val ruled = rules.filter { it.scope == RuleScope.APP && it.packageName != null }.associateBy { it.packageName!! }
        (byPkg.keys + ruled.keys).map { pkg ->
            val list = byPkg[pkg].orEmpty()
            val state = AppRules.stateFor(pkg, rules)
            AppRow(
                packageName = pkg,
                appName = list.firstOrNull()?.appName ?: ruled[pkg]?.label ?: pkg,
                count = list.size,
                filtered = list.count { it.level.isFiltered },
                state = state,
                summary = AppRules.summary(state) { catalog.label(it) },
            )
        }.sortedWith(compareByDescending<AppRow> { it.state.hasRule || it.state.personalRules.isNotEmpty() }.thenByDescending { it.count })
    }.combine(query) { list, q ->
        list?.filter { q.isBlank() || it.appName.contains(q.trim(), ignoreCase = true) || it.packageName.contains(q.trim(), ignoreCase = true) }
    }.storageRead(c, "AppRulesViewModel.apps").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)

    /** Remove one person's or conversation's own setting; the app default applies to them again. */
    fun removePersonalRule(rule: Rule) = viewModelScope.launch { c.repository.removeRule(rule.id) }

    /** Save the App rule sheet: Space, attention, collection. */
    fun apply(row: AppRow, spaceId: String?, attention: AppAttention, collect: Boolean) = viewModelScope.launch {
        c.repository.applyAppRule(row.packageName, row.appName, spaceId, attention, collect)
    }

    /** "Remove rule": back to Riyo deciding everything for this app. */
    fun remove(row: AppRow) = viewModelScope.launch { c.repository.removeAppRules(row.packageName) }
}

// ============================================================== Settings & privacy

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<RiyoSettings?> = c.settings.settings.storageRead(c, "SettingsViewModel.settings").stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val storedCount: StateFlow<Int> = c.repository.observeStoredCount().storageRead(c, "SettingsViewModel.storedCount").stateIn(viewModelScope, WhileSubscribed, 0)
    /** A1 Q1 a: the sealed lists that can't be read now, and (Q2) those that never can with this key: key names only, from a fresh read. */
    suspend fun sealedState(): Pair<Set<String>, Set<String>> = c.settings.current().let { it.sealedUnavailable to it.sealedUnreadable }
    /** A1 Q2 a: after the confirmation, start fresh the lists that can never be opened with this phone's key. */
    fun startUnreadableListsFresh(confirmed: Set<String>) = viewModelScope.launch { c.settings.startUnreadableListsFresh(confirmed) }

    fun completeOnboarding(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) c.settings.setUserName(name)
        // Approved option A (2026-10-04): Home waits for the first read of the shade, capture resumes (Decision 6: only
        // now), then what Android still shows is reconciled through the listener's normal catch-up.
        com.riyo.app.service.RiyoNotificationListener.beginSetupReconcile()
        c.settings.setOnboardingDone(true)
        c.settings.setCaptureLocked(false)              // Decision 6: capture resumes only now
        com.riyo.app.service.RiyoNotificationListener.runSetupReconcile()
    }

    fun replayOnboarding() = viewModelScope.launch { c.settings.setOnboardingDone(false) }
    fun setUserName(name: String) = viewModelScope.launch { c.settings.setUserName(name) }
    /** Records the outcome of an add-tile request the user started (an error keeps what was known). */
    fun recordTileRequest(outcome: com.riyo.app.domain.shortcuts.TileRequestOutcome) = viewModelScope.launch {
        val known = com.riyo.app.domain.shortcuts.Shortcuts.afterRequest(c.settings.current().tileKnown, outcome)
        c.settings.setTileKnown(known)
    }
    fun setFlowGuard(on: Boolean) = viewModelScope.launch { c.settings.setFlowGuard(on) }
    /** Phase 4F: the calm summary, at the times inferred from the user's own unlocks. */
    fun setDigest(on: Boolean) = viewModelScope.launch {
        val hours = c.settings.current().digestHours.ifEmpty { com.riyo.app.domain.engine.DigestTimes.infer(c.behaviour.rollups()) }
        c.settings.setDigest(on, hours)
    }
    fun setProcessingEnabled(v: Boolean) = viewModelScope.launch { c.settings.setProcessingEnabled(v) }
    fun setAutoClearNoise(v: Boolean) = viewModelScope.launch { c.settings.setAutoClearNoise(v) }
    /** Every app that notified you this week, for "Straight to Riyo" (busiest first). */
    val notifyingApps = MutableStateFlow<List<Triple<String, String, Int>>>(emptyList())
    // A storage failure is the explicit state (never "no apps"); any other failure keeps today's empty list.
    fun loadApps() = viewModelScope.launch {
        notifyingApps.value = runCatching { c.reads.read("SettingsViewModel.loadApps", { return@launch }) { c.repository.notifyingApps(c.apps.ownPackage) } }.getOrDefault(emptyList())
    }
    init { loadApps() }
    fun setRiyoOnly(pkg: String, on: Boolean) = viewModelScope.launch {
        c.settings.setRiyoOnly(pkg, on)
        if (on) com.riyo.app.service.RiyoNotificationListener.adopt(pkg)
    }
    /** A14 §2.9: the one-time relay notice, acknowledged from Settings. */
    fun acknowledgeRelayNotice() = viewModelScope.launch { c.settings.acknowledgeRelayNotice() }
    /** Contract V4 Decision 1-A: pull every app into Riyo; the evening summary at 20:00 comes with it (PM-5). */
    fun setPullMode(on: Boolean) = viewModelScope.launch {
        c.settings.setPullMode(on)
        if (on) {
            c.settings.setDigest(true, (c.settings.current().digestHours + 20).distinct().sorted())
            com.riyo.app.service.RiyoNotificationListener.adopt(null)
        }
        c.relay.refreshAll()
    }
    fun setPullException(pkg: String, excluded: Boolean) = viewModelScope.launch {
        c.settings.setPullException(pkg, excluded)
        if (!excluded) com.riyo.app.service.RiyoNotificationListener.adopt(pkg)
    }
    fun setRelayMissedCalls(on: Boolean) = viewModelScope.launch { c.settings.setRelayMissedCalls(on) }
    /** R2: whether Riyo can post its own notifications right now (else the relay keeps everything on the phone). */
    fun relayCanNotify(): Boolean = c.relay.canNotify()
    /** §8 Priority people and chats. */
    val priorityCandidates = MutableStateFlow<List<com.riyo.app.data.repository.PriorityCandidate>?>(null)
    // A storage failure is the explicit state (never "no people or chats"); any other failure keeps today's empty list.
    fun loadPriority() = viewModelScope.launch {
        priorityCandidates.value = runCatching { c.reads.read("SettingsViewModel.loadPriority", { return@launch }) { c.repository.priorityCandidates() } }.getOrDefault(emptyList())
    }
    fun setPriority(p: com.riyo.app.data.repository.PriorityCandidate, on: Boolean) = viewModelScope.launch {
        c.repository.setPriority(p, on)
        priorityCandidates.value = priorityCandidates.value?.map { if (it == p) it.copy(priority = on) else it }
    }
    fun setThemeMode(mode: String) = viewModelScope.launch { c.settings.setThemeMode(mode) }
    fun setRetentionDays(days: Int) = viewModelScope.launch {
        c.settings.setRetentionDays(days)
        c.retention.run()
    }

    /**
     * Delete history (Mio MB-2 E-13, spec S-15, signed M4 DH-B): IDLE, DELETING while the one transaction runs (no result is claimed
     * before the commit), FAILED when it did not commit (nothing changed: the dialog says W-80, Cancel only), DONE when it did. No count.
     */
    enum class DeleteHistoryState { IDLE, DELETING, FAILED, DONE }
    val deleteHistory = MutableStateFlow(DeleteHistoryState.IDLE)
    fun deleteAllHistory() = viewModelScope.launch {
        deleteHistory.value = DeleteHistoryState.DELETING
        val ok = c.repository.deleteAllHistory()
        // Contract v2.3 #52: the Riyo Year event counts go with the event ledger.
        if (ok) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { c.yearCounts.forgetEvents() } }
        deleteHistory.value = if (ok) DeleteHistoryState.DONE else DeleteHistoryState.FAILED
    }
    fun deleteHistoryDismissed() { deleteHistory.value = DeleteHistoryState.IDLE }
    /** Decision 6: a true reset, verified, then Riyo restarts at first run with capture locked until onboarding. */
    fun resetEverything() = c.appScope.launch {
        val app = c.appContext
        com.riyo.app.service.EraseEverything(app, c.database, c.settings, c.relay, allowed = c.allowed).run()
        com.riyo.app.service.EraseEverything.restart(app)
    }
    fun loadDemo() = c.appScope.launch { c.repository.loadDemoData() }
    fun clearDemo() = viewModelScope.launch { c.repository.clearDemoData() }

    /** Your setup (rules, custom Spaces, mode adjustments) as JSON for a file you choose. No notification content. */
    /** Contract v2.3 #50: the full backup file (saved and restored only when the user asks; see FullBackup). */
    private val fullBackup get() = c.fullBackup
    /** A full backup needs storage that opened normally (no backup of an empty stand-in database). */
    val fullBackupPossible: Boolean get() = c.storageUsable()
    suspend fun saveFullBackup(uri: android.net.Uri, password: CharArray) =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { fullBackup.save(uri, password) }
    suspend fun prepareRestore(uri: android.net.Uri, password: CharArray) =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { fullBackup.prepareRestore(uri, password) }

    suspend fun exportSetup(): String = c.repository.exportSetup(c.settings.modeSettingsRaw()).toJson()

    /** Adds what a setup file has and this phone doesn't. Returns rules added, or null if it isn't a Riyo setup file. */
    suspend fun importSetup(json: String): Int? {
        val backup = com.riyo.app.data.repository.SetupBackup.fromJson(json) ?: return null
        c.settings.importModeSettings(backup.modeSettings)
        return c.repository.importSetup(backup)
    }

    /** Optional contacts signal. Turning it on or off re-ranks what is stored. */

    /** Pilot report: preview exactly what would be shared, then share it (the tester does). */
    suspend fun pilotPreview(): String = c.pilot.text()
    fun sharePilot(onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(c.pilot.share()) }
    fun setPilotName(name: String) = viewModelScope.launch { c.settings.setPilotName(name) }

    /** Life 4A. */
    fun setMomentAlerts(on: Boolean) = viewModelScope.launch { c.settings.setMomentAlerts(on) }
    fun setSundayReset(on: Boolean) = viewModelScope.launch { c.settings.setSundayReset(on) }
    fun setLetterAlerts(on: Boolean) = viewModelScope.launch { c.settings.setLetterAlerts(on) }
    fun setSundayResetTime(day: Int, minuteOfDay: Int) = viewModelScope.launch { c.settings.setSundayResetTime(day, minuteOfDay) }
    fun setRitualsComingUp(on: Boolean) = viewModelScope.launch { c.settings.setRitualsComingUp(on) }
    fun setRelationshipSuggestions(on: Boolean) = viewModelScope.launch { c.settings.setRelationshipSuggestions(on) }
    fun setHideNames(on: Boolean) = viewModelScope.launch {
        com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames = on       // before the write, so the next Home pass already hides
        c.settings.setHideNames(on)
        c.relay.requestShade(urgent = true)      // 0.57.2 shade: names change at once (coalesced)
    }
    fun clearPeople() = viewModelScope.launch { c.people.clearAll() }
    /** Gate 3, Riyo Core: hidden people (to show again), and people being removed (counts only: sealed people are unreadable). */
    val hiddenPeople: StateFlow<List<com.riyo.app.domain.people.Person>> = c.people.observePeople().map { com.riyo.app.domain.people.PeopleList.hidden(it) }
        .storageRead(c, "SettingsViewModel.hiddenPeople").stateIn(viewModelScope, WhileSubscribed, emptyList())
    val removal: StateFlow<Pair<Int, Int>> = c.people.observeRemoval().storageRead(c, "SettingsViewModel.removal").stateIn(viewModelScope, WhileSubscribed, 0 to 0)
    fun unhide(p: com.riyo.app.domain.people.Person) = viewModelScope.launch { c.people.setHidden(p.id, false) }
    fun retryRemoval() = viewModelScope.launch { c.personPurge.run() }
    val peopleCounts: StateFlow<Pair<Int, Int>> = combine(c.people.observePeople(), c.people.observeMoments()) { p, m -> p.size to m.size }
        .storageRead(c, "SettingsViewModel.peopleCounts").stateIn(viewModelScope, WhileSubscribed, 0 to 0)

    fun setUseContacts(v: Boolean) = viewModelScope.launch {
        c.settings.setUseContacts(v)
        c.repository.rescoreAll()
    }

    /** Riyo access: remember Riyo asked once, so it can tell "refused" from "blocked" and never re-asks from a feature. */
    fun markAccessAsked(kind: com.riyo.app.domain.access.AccessKind) =
        viewModelScope.launch { c.settings.declineNoticed(com.riyo.app.domain.access.AccessPolicy.askedKey(kind)) }

    /**
     * Allowed on the Riyo access screen: switch on the feature that exists for it, so nothing else needs
     * setting up (each stays reversible where it lives). Alerts and special access need nothing more.
     */
    fun accessGranted(kind: com.riyo.app.domain.access.AccessKind, place: Pair<Double, Double>?) = viewModelScope.launch {
        when (kind) {
            com.riyo.app.domain.access.AccessKind.STEPS -> c.settings.setStepsEnabled(true)
            com.riyo.app.domain.access.AccessKind.PLACE -> place?.let { c.settings.setLifePlace(it.first, it.second) }
            com.riyo.app.domain.access.AccessKind.CALENDAR -> { c.settings.setLio(calendar = true); runCatching { c.lio.scan() } }
            com.riyo.app.domain.access.AccessKind.CONTACTS -> { c.settings.setUseContacts(true); c.repository.rescoreAll() }
            else -> {}
        }
    }
}




// ============================================================== Your signal (notification intelligence)

/** Your signal for Today, 7 Days or 30 Days: received / surfaced / handled / held quietly, by area, and day by day. */
class SignalViewModel(private val c: AppContainer) : ViewModel() {
    enum class Period(val label: String, val days: Int) { TODAY("Today", 1), WEEK("7 Days", 7), MONTH("30 Days", 30) }
    val period = MutableStateFlow(Period.TODAY)

    data class State(
        val loaded: Boolean = false,
        val period: Period = Period.TODAY,
        val counts: com.riyo.app.domain.engine.SignalCounts? = null,
        /** Received per day for the last 30 days, oldest first (Riyo's 90-day counters). */
        val days: List<com.riyo.app.domain.engine.SignalDay> = emptyList(),
        /** Notifications are kept this many days: the breakdown never reaches further back. */
        val keptDays: Int = 7,
        val compare: String? = null,
    )

    private val zone = java.time.ZoneId.systemDefault()
    private val dayKeyFmt = java.time.format.DateTimeFormatter.ISO_LOCAL_DATE

    val state: StateFlow<State> = combine(c.repository.observeAll(), catalogOf(c), minuteTicker, c.settings.settings,
        combine(period, c.repository.observeStatsSince(java.time.LocalDate.now().minusDays(29))) { p, s -> p to s }) { all, catalog, now, prefs, (per, stats) ->
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // The same window as Spio and Home ("today" = the last 24 hours), so every count on screen agrees.
        val from = now - per.days * DAY
        val counts = com.riyo.app.domain.engine.NotificationSignal.of(all, from, now) { n -> catalog.label(com.riyo.app.domain.engine.SpaceLenses.spaceOf(n, catalog::isActive)) }
        val byDay = stats.associate { it.day to (it.captured + it.grouped) }
        val days = (29 downTo 0).map { k -> today.minusDays(k.toLong()).let { d -> com.riyo.app.domain.engine.SignalDay(d, byDay[d.format(dayKeyFmt)] ?: 0) } }
        State(true, per, counts, days, prefs.retentionDays, com.riyo.app.domain.engine.NotificationSignal.compareLine(days))
    }.storageRead(c, "SignalViewModel.state").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, State())
}

/**
 * WHAT RIYO HAS LEARNED (docs/RIYO_PERSONAL_INTELLIGENCE_ARCHITECTURE.md §6): every pattern Riyo uses, with its
 * evidence and a Forget. Habits come from usage records (when, how long; never content); people and chats from
 * how you treated their notifications (counts only). Nothing outside the privacy boundary appears here.
 */
class LearnedViewModel(private val c: AppContainer) : ViewModel() {
    data class HabitRow(val habit: com.riyo.app.domain.behaviour.Habit, val appName: String, val line: String, val evidence: String)
    data class PersonRow(val pkg: String, val appName: String, val key: String, val name: String, val group: Boolean, val line: String)
    data class State(val loaded: Boolean = false, val usageOn: Boolean = false, val habits: List<HabitRow> = emptyList(), val people: List<PersonRow> = emptyList())

    private val reload = MutableStateFlow(0)
    val state: StateFlow<State> = combine(c.settings.settings, c.repository.observeLearningRows(), reload) { prefs, rows, _ -> prefs to rows }
        .map { (prefs, rows) ->
            val zone = java.time.ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val usageOn = prefs.behaviour.enabled && c.behaviour.hasAccess()
            val sessions = if (usageOn) runCatching { c.behaviour.sessions(now - 14 * DAY, now) }.getOrDefault(emptyList()) else emptyList()
            val habits = com.riyo.app.domain.behaviour.Habits.find(sessions, zone, java.time.LocalDate.now(zone), label = { c.apps.label(it) },
                forgotten = prefs.forgottenLearning, exclude = setOf(c.apps.ownPackage))
                .map { h -> val name = c.apps.label(h.packageName); HabitRow(h, name, com.riyo.app.domain.behaviour.Habits.line(h, name),
                    "Inferred · ${com.riyo.app.domain.engine.ClaimWords.strength(h.days)} · " + com.riyo.app.domain.behaviour.Habits.evidence(h)) }   // Invariant 8 #5
            val people = rows.filter { it.key.isNotBlank() && it.snapshot.posted >= 5 && com.riyo.app.domain.behaviour.LearningBoundary.appAllowed(it.packageName, it.appName) }
                .sortedByDescending { it.snapshot.posted }.take(30).map { r ->
                    val group = r.key.startsWith(com.riyo.app.domain.model.Conversation.BEHAVIOR_PREFIX)
                    val name = r.key.removePrefix(com.riyo.app.domain.model.Conversation.BEHAVIOR_PREFIX)
                    val s = r.snapshot
                    val acted = s.opened + s.handled
                    val line = when {
                        acted == 0 && s.posted >= 15 -> "${s.posted} notifications, none opened in Riyo or your shade"
                        else -> "You opened or dealt with $acted of ${s.posted}"
                    }
                    PersonRow(r.packageName, r.appName, r.key, name, group, "Inferred · ${com.riyo.app.domain.engine.ClaimWords.strength(s.posted)} · $line")   // Invariant 8 #5
                }
            State(true, usageOn, habits, people)
        }.storageRead(c, "LearnedViewModel.state").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, State())

    fun forgetHabit(key: String) = viewModelScope.launch { c.settings.forgetLearning(key) }
    fun forgetPerson(pkg: String, key: String) = viewModelScope.launch { c.repository.forgetBehavior(pkg, key); reload.value++ }
}

/** The Notification Centre (domain/engine/NotificationCentre): what Riyo moved out of the shade, today, and search. */
class CentreViewModel(private val c: AppContainer) : ViewModel() {
    /** Decision 9: gaps of 30 min or more in the last 30 days, logged in the Centre (interval only). */
    val gaps: StateFlow<List<com.riyo.app.domain.engine.BlindPeriod>> = c.visibility.observePeriods(System.currentTimeMillis() - 30 * DAY)
        .map { ps -> ps.filter { it.end != null && com.riyo.app.domain.engine.Visibility.level(it.duration(it.end)) == com.riyo.app.domain.engine.GapLevel.NOTICE_AND_NOTIFY } }
        .storageRead(c, "CentreViewModel.gaps").catch { emit(emptyList()) }.stateIn(viewModelScope, WhileSubscribed, emptyList())
    val query = MutableStateFlow("")
    data class State(val loaded: Boolean = false, val view: com.riyo.app.domain.engine.CentreView? = null, val results: List<RiyoNotification> = emptyList(), val now: Long = 0)

    val state: StateFlow<State> = combine(c.repository.observeAll(), query, minuteTicker) { all, q, now ->
        State(true, com.riyo.app.domain.engine.NotificationCentre.of(all, now), com.riyo.app.domain.engine.NotificationCentre.search(all, q, now), now)
    }.storageRead(c, "CentreViewModel.state").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, State())

    /** Opened from the centre: like tapping Riyo's notification (the chat opens; it leaves the centre). */
    fun opened(n: RiyoNotification) = viewModelScope.launch { c.repository.reactedToRelay(n.packageName, listOf(n.id), com.riyo.app.domain.model.ShadeReaction.OPENED) }
    /** "Clear": like swiping them away from the shade. */
    fun clear(pkg: String, ids: List<Long>) = viewModelScope.launch { c.repository.reactedToRelay(pkg, ids, com.riyo.app.domain.model.ShadeReaction.DISMISSED) }
    fun clearAll(groups: List<com.riyo.app.domain.engine.CentreGroup>) = viewModelScope.launch {
        groups.forEach { g -> c.repository.reactedToRelay(g.pkg, g.items.map { it.id }, com.riyo.app.domain.model.ShadeReaction.DISMISSED) }
    }
}
