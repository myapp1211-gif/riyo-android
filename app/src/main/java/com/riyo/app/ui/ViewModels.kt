package com.riyo.app.ui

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
import com.riyo.app.data.repository.NotificationRepository.Companion.DAY
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.DashboardSnapshot
import com.riyo.app.domain.engine.Digest
import com.riyo.app.domain.engine.DigestGenerator
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.SpaceLearning
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.AppRuleState
import com.riyo.app.domain.engine.AppRules
import com.riyo.app.domain.engine.PrioritySuggestion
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime

private val WhileSubscribed = SharingStarted.WhileSubscribed(5_000)

/** One factory for every screen; nav arguments arrive through SavedStateHandle. */
object RiyoViewModels {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer { HomeViewModel(container()) }
        initializer { SpacesViewModel(container()) }
        initializer { HistoryViewModel(container()) }
        initializer { DiagnosticsViewModel(container()) }
        initializer { ModesViewModel(container()) }
        initializer { SpaceDetailViewModel(container(), createSavedStateHandle()) }
        initializer { NotificationDetailViewModel(container(), createSavedStateHandle()) }
        initializer { DigestViewModel(container()) }
        initializer { LearningViewModel(container()) }
        initializer { AppRulesViewModel(container()) }
        initializer { SettingsViewModel(container()) }
        initializer { InsightsViewModel(container()) }
    }

    private fun androidx.lifecycle.viewmodel.CreationExtras.container(): AppContainer =
        (this[APPLICATION_KEY] as RiyoApplication).container
}

// ============================================================== Home

/** All Spaces (defaults + the user's custom Spaces), kept current as the user edits them. */
internal fun catalogOf(c: AppContainer): Flow<SpaceCatalog> = c.repository.observeCustomSpaces().map { SpaceCatalog(it) }

/** Emits once a minute so time-based views (NOW/TODAY, "due tomorrow") stay correct. */
private val minuteTicker = flow {
    while (true) {
        emit(System.currentTimeMillis())
        delay(60_000)
    }
}

data class HomeState(
    val loaded: Boolean = false,
    val greeting: String = "",
    val userName: String = "",
    val snapshot: DashboardSnapshot? = null,
    val awayCount: Int = 0,
    val awayImportant: Int = 0,
    val processingEnabled: Boolean = true,
    val now: Long = System.currentTimeMillis(),
    val mode: AttentionMode = AttentionMode.NORMAL,
)

/**
 * Home is the attention dashboard (it absorbed the v0.2 Attention tab): NOW / TODAY / LATER with
 * ✓ handled and "Not important" on every item, then Spaces.
 */
class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<HomeState> = combine(c.repository.observeAll(), c.settings.settings, catalogOf(c), minuteTicker) { all, prefs, catalog, now ->
        val away = all.filter { it.postedAt >= maxOf(prefs.lastDigestSeenAt, now - DAY) }
        HomeState(
            loaded = true,
            greeting = greeting(),
            userName = prefs.userName,
            snapshot = Dashboard.build(all, now, catalog = catalog, mode = prefs.mode),
            awayCount = away.size,
            awayImportant = away.count { it.needsAttention },
            processingEnabled = prefs.processingEnabled,
            now = now,
            mode = prefs.mode.mode,
        )
    }.stateIn(viewModelScope, WhileSubscribed, HomeState())

    /** Switch attention mode (manual only). Changes treatment, never data. */
    fun setMode(mode: AttentionMode, onChanged: (AttentionMode) -> Unit) = viewModelScope.launch {
        if (c.settings.setMode(mode)) {
            c.repository.countModeChange()
            onChanged(mode)
        }
    }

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

class SpacesViewModel(private val c: AppContainer) : ViewModel() {
    /** Why the last create was refused, shown in the Create Space dialog. */
    val createProblem = MutableStateFlow<String?>(null)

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
    )

    val state: StateFlow<State> = combine(c.repository.observeAll(), catalogOf(c), minuteTicker) { all, catalog, now ->
        // Same window as Home: what is happening in each Space now (History has everything older).
        val live = all.filter { now - it.postedAt <= DAY }
        State(
            spaces = Dashboard.summarizeSpaces(live, now, catalog = catalog),
            attentionCount = live.count { AttentionPlanner.isOpen(it, now) },
            filteredCount = live.count { !it.needsAttention && it.level.isFiltered },
        )
    }.stateIn(viewModelScope, WhileSubscribed, State())
}

// ============================================================== History

/** Secondary screen: everything Riyo kept, in any state. The primary product stays Attention on Home. */
class HistoryViewModel(c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(HistoryFilter.ALL)

    data class State(val items: List<RiyoNotification>? = null, val retentionDays: Int = 7, val now: Long = 0)

    val state: StateFlow<State> = combine(c.repository.observeAll(), c.settings.settings, query, filter, minuteTicker) { all, prefs, q, f, now ->
        State(History.select(all, f, q, now), prefs.retentionDays, now)
    }.stateIn(viewModelScope, WhileSubscribed, State())
}

// ============================================================== Custom Spaces (managed from the Spaces tab)

/** User-facing reason a Space name was refused, or null when it is fine. */
fun spaceNameProblem(check: SpaceNameCheck): String? = when (check) {
    is SpaceNameCheck.Ok -> null
    SpaceNameCheck.Blank -> "Give the Space a name."
    SpaceNameCheck.TooLong -> "Keep it under ${SpaceNames.MAX_LENGTH} characters."
    is SpaceNameCheck.SameAsDefault -> "${check.space.label} is already one of Riyo's Spaces. Move things there instead."
    is SpaceNameCheck.SameAsCustom -> "You already have a Space called ${check.space.name}."
}

// ============================================================== Diagnostics (developer)

class DiagnosticsViewModel(c: AppContainer) : ViewModel() {
    val report: StateFlow<ValidationReport?> =
        combine(
            c.repository.observeAll(), c.repository.observeStats(), c.settings.settings, minuteTicker,
            combine(c.repository.observeRules(), c.repository.observeLearningRows()) { rules, rows -> LearningCounts.of(rules, rows) },
        ) { all, stats, prefs, now, learning ->
            ValidationMetrics.compute(all, stats, now, mode = prefs.mode, learning = learning)
        }.stateIn(viewModelScope, WhileSubscribed, null)
}

// ============================================================== Attention & modes (Settings)

/** Explains each mode and lets the user adjust how a mode treats each Space. The selector lives on Home. */
class ModesViewModel(private val c: AppContainer) : ViewModel() {
    data class State(val current: ModeContext = ModeContext.NORMAL, val catalog: SpaceCatalog = SpaceCatalog.EMPTY)

    val state: StateFlow<State> = combine(c.settings.settings, catalogOf(c)) { prefs, catalog -> State(prefs.mode, catalog) }
        .stateIn(viewModelScope, WhileSubscribed, State())

    fun setTreatment(mode: AttentionMode, spaceId: String, treatment: SpaceTreatment) = viewModelScope.launch {
        c.settings.setSpaceTreatment(mode, spaceId, treatment)
    }

    fun resetMode(mode: AttentionMode) = viewModelScope.launch {
        (Category.entries.map { it.name } + state.value.catalog.custom.map { it.id }).forEach { c.settings.setSpaceTreatment(mode, it, null) }
    }
}

// ============================================================== Space detail

enum class ListFilter(val label: String) { ALL("All"), IMPORTANT("Important"), UNREAD("Unread"), FILTERED("Filtered"), HANDLED("Handled") }

/** Route key: a Category name, or one of the virtual views below. */
object VirtualCategory {
    const val IMPORTANT = "IMPORTANT"
    const val FILTERED = "FILTERED"
    const val ALL = "ALL"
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
    }.stateIn(viewModelScope, SharingStarted.Eagerly, if (SpaceIds.isCustom(key)) "" else (category?.label ?: ""))

    val customSpace: StateFlow<CustomSpace?> = catalogOf(c).map { it.custom(key) }.stateIn(viewModelScope, WhileSubscribed, null)

    /** Position among custom Spaces, for enabling Move earlier / later. */
    val customPosition: StateFlow<Pair<Int, Int>?> = catalogOf(c).map { cat ->
        cat.custom.indexOfFirst { it.id == key }.takeIf { it >= 0 }?.let { it to cat.custom.size }
    }.stateIn(viewModelScope, WhileSubscribed, null)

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
        }.stateIn(viewModelScope, WhileSubscribed, null)

    val categoryMuted: StateFlow<Boolean> = c.repository.observeRules().map { rules ->
        isSpace && rules.any { it.scope == RuleScope.CATEGORY && it.spaceKey == key && it.action == RuleAction.MUTE }
    }.stateIn(viewModelScope, WhileSubscribed, false)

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

    val catalog: StateFlow<SpaceCatalog> = catalogOf(c).stateIn(viewModelScope, WhileSubscribed, SpaceCatalog.EMPTY)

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
    val typeIgnored: Boolean = false,
    val conversationPrioritized: Boolean = false,
    val conversationMuted: Boolean = false,
)

class NotificationDetailViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val id: Long = handle.get<Long>("id") ?: -1L

    val notification: StateFlow<RiyoNotification?> =
        c.repository.observeNotification(id).stateIn(viewModelScope, WhileSubscribed, null)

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
            typeIgnored = has(RuleScope.APP_CATEGORY, RuleAction.MUTE) {
                it.packageName == n.packageName && it.spaceKey == n.spaceId
            },
            conversationPrioritized = conversationRule(n, rules, RuleAction.PRIORITIZE),
            conversationMuted = conversationRule(n, rules, RuleAction.MUTE),
        )
    }.stateIn(viewModelScope, WhileSubscribed, RuleState())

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
    }.stateIn(viewModelScope, WhileSubscribed, null)

    /** The "treat as important?" question for this item's person or conversation, if Riyo has one. */
    val prioritySuggestion: StateFlow<PrioritySuggestion?> = combine(notification, c.repository.observePrioritySuggestions()) { n, list ->
        if (n == null) null
        else list.firstOrNull { s ->
            s.packageName == n.packageName && (
                (s.isConversation && n.conversation?.takeIf { it.isGroup }?.name.equals(s.name, true)) ||
                    (!s.isConversation && n.sender.equals(s.name, true))
                )
        }
    }.stateIn(viewModelScope, WhileSubscribed, null)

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

    val catalog: StateFlow<SpaceCatalog> = catalogOf(c).stateIn(viewModelScope, WhileSubscribed, SpaceCatalog.EMPTY)

    /** The Space rule that applies to this item (sender rule first, then app rule), if any. */
    val spaceRule: StateFlow<Rule?> = combine(notification, c.repository.observeRules()) { n, rules ->
        if (n == null) null
        else rules.filter { it.action == RuleAction.MOVE_TO_SPACE && it.matchesSource(n.packageName, n.sender) }
            .maxWithOrNull(compareBy<Rule> { it.specificity }.thenBy { it.createdAt })
    }.stateIn(viewModelScope, WhileSubscribed, null)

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
        .stateIn(viewModelScope, WhileSubscribed, null)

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

// ============================================================== Digest

enum class DigestWindow(val label: String) { SINCE_LAST_VISIT("Since last visit"), TODAY("Today") }

class DigestViewModel(private val c: AppContainer) : ViewModel() {
    val window = MutableStateFlow(DigestWindow.SINCE_LAST_VISIT)
    private val generator = DigestGenerator()

    val digest: StateFlow<Digest?> = combine(c.repository.observeAll(), c.settings.settings, window, catalogOf(c)) { all, prefs, w, catalog ->
        val start = when (w) {
            DigestWindow.TODAY -> startOfToday()
            // "Away" never reaches back more than a day, so the digest stays short.
            DigestWindow.SINCE_LAST_VISIT -> maxOf(prefs.lastDigestSeenAt, System.currentTimeMillis() - DAY)
        }
        generator.build(all, start, now = System.currentTimeMillis(), catalog = catalog)
    }.stateIn(viewModelScope, WhileSubscribed, null)

    fun markCaughtUp() = viewModelScope.launch { c.settings.setLastDigestSeenAt(System.currentTimeMillis()) }
}

// ============================================================== Learning & rules

class LearningViewModel(private val c: AppContainer) : ViewModel() {
    val learned: StateFlow<List<LearnedPreference>> = c.repository.observeLearned()
        .map { list -> list.filter { it.adjustment != 0 || it.snapshot.useful + it.snapshot.notUseful > 0 }.sortedByDescending { kotlin.math.abs(it.adjustment) } }
        .stateIn(viewModelScope, WhileSubscribed, emptyList())

    val rules: StateFlow<List<Rule>> = c.repository.observeRules().stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Your rules": what the user told Riyo, each as a plain sentence (privacy rules live in App rules). */
    val ruleLines: StateFlow<List<Pair<Rule, RuleLine>>> = combine(c.repository.observeRules(), catalogOf(c)) { rules, catalog ->
        rules.filter { it.action != RuleAction.EXCLUDE }.map { it to RuleText.describe(it, catalog) }.sortedBy { it.second.group.ordinal }
    }.stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Learned patterns" from Move to Space, before (or without) any rule. */
    val movePatterns: StateFlow<List<String>> = combine(c.repository.observeAllCorrections(), catalogOf(c)) { corrections, catalog ->
        SpaceLearning.patterns(corrections, catalog)
    }.stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Suggestions": only these can turn a pattern into a rule, and only with Always do this. */
    val suggestions: StateFlow<List<SpaceSuggestion>> =
        combine(c.repository.observeAllCorrections(), c.repository.observeRules(), catalogOf(c)) { corrections, rules, catalog ->
            SpaceLearning.suggestionsForAll(corrections, rules, catalog)
        }.stateIn(viewModelScope, WhileSubscribed, emptyList())

    /** "Treat Sales Team as important?" for people and conversations the user keeps acting on. */
    val prioritySuggestions: StateFlow<List<PrioritySuggestion>> =
        c.repository.observePrioritySuggestions().stateIn(viewModelScope, WhileSubscribed, emptyList())

    fun acceptPriority(s: PrioritySuggestion) = viewModelScope.launch { c.repository.acceptPrioritySuggestion(s) }
    fun declinePriority(s: PrioritySuggestion) = viewModelScope.launch { c.repository.declinePrioritySuggestion(s) }

    fun accept(s: SpaceSuggestion) = viewModelScope.launch { c.repository.acceptSpaceSuggestion(s.packageName, s.appName, s.toSpaceId) }
    fun decline(s: SpaceSuggestion) = viewModelScope.launch { c.repository.declineSpaceSuggestion(s.packageName, s.toSpaceId) }

    fun removeRule(id: Long) = viewModelScope.launch { c.repository.removeRule(id) }
    fun resetLearning() = viewModelScope.launch { c.repository.resetLearning() }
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
    val catalog: StateFlow<SpaceCatalog> = catalogOf(c).stateIn(viewModelScope, WhileSubscribed, SpaceCatalog.EMPTY)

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
    }.stateIn(viewModelScope, WhileSubscribed, null)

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
    val settings: StateFlow<RiyoSettings?> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val storedCount: StateFlow<Int> = c.repository.observeStoredCount().stateIn(viewModelScope, WhileSubscribed, 0)

    fun completeOnboarding(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) c.settings.setUserName(name)
        c.settings.setLastDigestSeenAt(System.currentTimeMillis())
        c.settings.setOnboardingDone(true)
    }

    fun replayOnboarding() = viewModelScope.launch { c.settings.setOnboardingDone(false) }
    fun setUserName(name: String) = viewModelScope.launch { c.settings.setUserName(name) }
    fun setProcessingEnabled(v: Boolean) = viewModelScope.launch { c.settings.setProcessingEnabled(v) }
    fun setAutoClearNoise(v: Boolean) = viewModelScope.launch { c.settings.setAutoClearNoise(v) }
    fun setRetentionDays(days: Int) = viewModelScope.launch {
        c.settings.setRetentionDays(days)
        c.repository.pruneOld(days)
    }

    fun deleteAllHistory() = viewModelScope.launch { c.repository.deleteAllHistory() }
    fun resetEverything() = viewModelScope.launch { c.repository.resetEverything() }
    fun loadDemo() = c.appScope.launch { c.repository.loadDemoData() }
    fun clearDemo() = viewModelScope.launch { c.repository.clearDemoData() }
}

// ============================================================== Insights

data class InsightsState(
    val loaded: Boolean = false,
    val today: Int = 0,
    val todayFiltered: Int = 0,
    val todayImportant: Int = 0,
    val weekTotal: Int = 0,
    val weekFiltered: Int = 0,
    val avgPerDay: Int = 0,
    val daysOfData: Int = 0,
    val bySpace: List<Pair<Category, Int>> = emptyList(),
    val mostFilteredApps: List<Pair<String, Int>> = emptyList(),
    val importantSenders: List<Pair<String, Int>> = emptyList(),
    val mutedApps: List<String> = emptyList(),
    val perDay: List<Pair<String, Int>> = emptyList(),
    /** Times this week the user tapped or swiped a notification in the shade (a phone-checking proxy). */
    val weekReactions: Int = 0,
    /** Of those, reactions to things Riyo had already filtered as low value. */
    val weekReactionsToNoise: Int = 0,
    val reactionsPerDay: List<Pair<String, Int>> = emptyList(),
)

class InsightsViewModel(c: AppContainer) : ViewModel() {
    val state: StateFlow<InsightsState> = combine(c.repository.observeAll(), c.repository.observeRules()) { all, rules ->
        val real = all.filter { !it.isDemo }.ifEmpty { all }   // demo data only if nothing real yet
        val today0 = startOfToday()
        val week0 = today0 - 6 * DAY
        val today = real.filter { it.postedAt >= today0 }
        val week = real.filter { it.postedAt >= week0 }
        val zone = java.time.ZoneId.systemDefault()
        fun dayOf(ts: Long) = java.time.Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
        val byDay = week.groupBy { dayOf(it.postedAt) }
        val reactions = real.filter { it.reaction != ShadeReaction.NONE && (it.reactedAt ?: 0) >= week0 }
        val reactionsByDay = reactions.groupBy { dayOf(it.reactedAt!!) }
        val days = (6 downTo 0).map { java.time.LocalDate.now().minusDays(it.toLong()) }
        InsightsState(
            loaded = true,
            today = today.size,
            todayFiltered = today.count { it.level.isFiltered && !it.isPinned },
            todayImportant = today.count { it.needsAttention },
            weekTotal = week.size,
            weekFiltered = week.count { it.level.isFiltered && !it.isPinned },
            avgPerDay = if (byDay.isEmpty()) 0 else week.size / byDay.size,
            daysOfData = byDay.size,
            bySpace = week.groupingBy { it.space }.eachCount().toList().sortedByDescending { it.second },
            mostFilteredApps = week.filter { it.level.isFiltered }.groupingBy { it.appName }.eachCount().toList()
                .sortedByDescending { it.second }.take(5),
            importantSenders = week.filter { it.needsAttention }.groupingBy { it.sender ?: it.appName }.eachCount().toList()
                .sortedByDescending { it.second }.take(5),
            mutedApps = rules.filter { it.action == RuleAction.MUTE || it.action == RuleAction.EXCLUDE }.map { it.label },
            perDay = days.map { d -> d.dayOfWeek.name.take(1) to (byDay[d]?.size ?: 0) },
            weekReactions = reactions.size,
            weekReactionsToNoise = reactions.count { it.level.isFiltered },
            reactionsPerDay = days.map { d -> d.dayOfWeek.name.take(1) to (reactionsByDay[d]?.size ?: 0) },
        )
    }.stateIn(viewModelScope, WhileSubscribed, InsightsState())
}
