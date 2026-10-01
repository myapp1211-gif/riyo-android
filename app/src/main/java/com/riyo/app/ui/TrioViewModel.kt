package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.behaviour.AppCategories
import com.riyo.app.domain.behaviour.AttentionCategory
import com.riyo.app.domain.behaviour.ExperimentStatus
import com.riyo.app.domain.behaviour.ExperimentType
import com.riyo.app.domain.behaviour.Intervention
import com.riyo.app.domain.behaviour.MetricKind
import com.riyo.app.domain.behaviour.MetricSpec
import com.riyo.app.domain.behaviour.SrioBuilder
import com.riyo.app.domain.life.DemoWeeks
import com.riyo.app.domain.life.Domain
import com.riyo.app.domain.life.LifeDay
import com.riyo.app.domain.life.LifePattern
import com.riyo.app.domain.life.LifePatternType
import com.riyo.app.domain.life.LifeReading
import com.riyo.app.domain.life.LifeState
import com.riyo.app.domain.life.LifeStateEngine
import com.riyo.app.domain.life.LifeTreeRenderModel
import com.riyo.app.domain.life.LifeTreeRenderer
import com.riyo.app.domain.life.PersonalRecord
import com.riyo.app.domain.life.PersonalRecords
import com.riyo.app.domain.life.Recognition
import com.riyo.app.domain.life.RecognitionLevel
import com.riyo.app.domain.life.Solar
import com.riyo.app.domain.life.SunVisual
import com.riyo.app.domain.model.EventType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** A gentle, optional, time-limited experiment Life Tree can offer from a pattern (Phase L). */
data class LifeExperimentOffer(val type: ExperimentType, val title: String, val hypothesis: String, val metric: MetricSpec, val pattern: LifePatternType)

data class TrioUi(
    val loaded: Boolean = false,
    val model: LifeTreeRenderModel? = null,
    val reading: LifeReading? = null,
    val states: List<LifeState> = emptyList(),
    val days: List<LifeDay> = emptyList(),
    val recognitions: List<Recognition> = emptyList(),
    val records: List<PersonalRecord> = emptyList(),
    val offer: LifeExperimentOffer? = null,
    val activeExperiments: Int = 0,
    /** Non-null while showing a labelled synthetic demo instead of the user's data. */
    val demo: DemoWeeks.Kind? = null,
    val usageAccess: Boolean = false,
    val behaviourOn: Boolean = false,
    val stepsOn: Boolean = false,
    val placeKnown: Boolean = false,
    val birthYear: Int? = null,
    // Real-life moments for Trio's lights (Lio confirmed + open questions, People's saved dates). Never invented.
    val memories: List<com.riyo.app.domain.lio.LioMemory> = emptyList(),
    val candidates: List<com.riyo.app.domain.lio.MomentCandidate> = emptyList(),
    val moments: List<com.riyo.app.domain.people.LifeMoment> = emptyList(),
    // Real-world events from notifications (finished trips, deliveries…) for crystals. Labels only, never text.
    val events: List<com.riyo.app.domain.engine.EventThread> = emptyList(),
    /** What Health Connect lets Riyo read (empty = not allowed or not on this phone). */
    val health: Set<com.riyo.app.data.repository.HealthType> = emptySet(),
)

class TrioViewModel(private val c: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(TrioUi())
    val ui: StateFlow<TrioUi> = _ui
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private var lastReading: LifeReading? = null

    init {
        viewModelScope.launch { while (true) { refresh(); delay(15 * 60_000L) } }
    }

    private suspend fun categoryOf(): (String) -> AttentionCategory {
        val s = c.settings.current()
        val notes = c.repository.observeAll().first()
        val evidence = SrioBuilder.evidence(notes.map { n ->
            val t = n.event?.type
            Triple(n.packageName, n.conversation != null && t?.isFinancial != true && t != EventType.OTP,
                when { t == EventType.DELIVERY -> "DELIVERY"; t?.isFinancial == true && t != EventType.OTP -> "MONEY"; else -> null })
        })
        return { pkg -> AppCategories.resolve(AttentionCategory.fromName(s.behaviour.appCategories[pkg]), evidence[pkg], c.apps.declaredCategory(pkg)).first }
    }

    /** Recompute (background) and redraw. Cheap when nothing changed: past days and states are cached. */
    fun refresh() = viewModelScope.launch {
        val demo = _ui.value.demo
        if (demo != null) { showDemo(demo); return@launch }
        val s = c.settings.current()
        val access = c.behaviour.hasAccess()
        val reading = withContext(Dispatchers.Default) {
            if (s.behaviour.enabled && access) runCatching { c.behaviour.collectIfDue(60_000L) }
            c.life.refresh(categoryOf(), access && s.behaviour.enabled, zone = zone)
        }
        val days = c.life.days()
        val states = c.life.observeStates().first()
        val recognitions = c.life.observeRecognitions().first()
        val experiments = c.change.observeExperiments().first().filter { it.status == ExperimentStatus.ACTIVE }
        val r = reading ?: LifeStateEngine.read(days, LocalDate.now(zone), zone, states.lastOrNull(), access, c.repository.observeAll().first().isNotEmpty())
        lastReading = r
        val buds = experiments.mapNotNull { domainOf(it.type) }.toSet()
        val blooms = recognitions.filter { it.level == RecognitionLevel.ESTABLISHED || it.level == RecognitionLevel.EMBEDDED }.map { it.kind.branch }.toSet()
        val model = LifeTreeRenderer.model(r.state, states.ifEmpty { listOf(r.state) }, days, r.sentence.text, c.settings.lifeSeed(), sun(s.lifeLat, s.lifeLon), buds, blooms)
        _ui.value = TrioUi(
            loaded = true, model = model, reading = r, states = states, days = days, recognitions = recognitions,
            records = PersonalRecords.of(days, states, zone), offer = if (experiments.isEmpty()) offer(r.patterns) else null,
            activeExperiments = experiments.size, demo = null, usageAccess = access, behaviourOn = s.behaviour.enabled,
            stepsOn = s.stepsEnabled, placeKnown = s.lifeLat != null, birthYear = s.birthYear,
            memories = runCatching { c.lio.memories() }.getOrDefault(emptyList()),
            candidates = runCatching { c.lio.observeOpen().first() }.getOrDefault(emptyList()),
            moments = runCatching { c.people.observeMoments().first() }.getOrDefault(emptyList()),
            events = runCatching { com.riyo.app.domain.engine.EventThreads.link(c.repository.observeAll().first()).values.distinctBy { it.key } }.getOrDefault(emptyList()),
            health = runCatching { c.health.granted() }.getOrDefault(emptySet()),
        )
    }

    private fun sun(lat: Double?, lon: Double?): SunVisual {
        val now = System.currentTimeMillis()
        val place = Solar.place(lat, lon, zone)
        val t = Solar.times(LocalDate.now(zone), place, zone)
        val (elev, az) = Solar.position(now, place)
        val local = java.time.LocalTime.now(zone)
        return SunVisual(elev, az, t.sunrise, t.sunset, place.approximate, local.hour + local.minute / 60f)
    }

    /** A labelled synthetic week (never mixed with real data). Null returns to the user's own tree. */
    fun demo(kind: DemoWeeks.Kind?) {
        _ui.value = _ui.value.copy(demo = kind)
        if (kind == null) refresh() else viewModelScope.launch { showDemo(kind) }
    }

    private suspend fun showDemo(kind: DemoWeeks.Kind) {
        val (days, readings) = withContext(Dispatchers.Default) {
            val end = LocalDate.now(zone)
            DemoWeeks.days(kind, end, zone) to DemoWeeks.states(kind, end, zone)
        }
        val r = readings.last()
        val s = c.settings.current()
        val model = LifeTreeRenderer.model(r.state, readings.map { it.state }, days, r.sentence.text, c.settings.lifeSeed(), sun(s.lifeLat, s.lifeLon))
        _ui.value = _ui.value.copy(loaded = true, model = model, reading = r, states = readings.map { it.state }, days = days,
            recognitions = emptyList(), records = PersonalRecords.of(days, readings.map { it.state }, zone), offer = null, demo = kind)
    }

    private fun domainOf(t: ExperimentType): Domain? = when (t) {
        ExperimentType.SLEEP -> Domain.REST; ExperimentType.EVENING_CHECKS -> Domain.DIGITAL; ExperimentType.FOCUS_WINDOW -> Domain.WORK
        ExperimentType.APP -> Domain.DIGITAL; ExperimentType.NOTIFICATIONS -> Domain.RELATIONSHIPS; ExperimentType.CUSTOM -> Domain.PERSONAL
    }

    /** One optional experiment from the most persistent pattern Life Tree can measure (Phase L). */
    private fun offer(patterns: List<LifePattern>): LifeExperimentOffer? {
        val p = patterns.filter { it.confidence.ordinal >= com.riyo.app.domain.behaviour.Confidence.LOW.ordinal }.sortedByDescending { it.persistence }
        p.firstOrNull { it.type == LifePatternType.LATE_RHYTHM }?.let {
            return LifeExperimentOffer(ExperimentType.SLEEP, "End phone use 30 minutes earlier for 7 nights",
                "Ending earlier may change how much your phone is in use late at night.", MetricSpec(MetricKind.LATE_NIGHT), it.type)
        }
        p.firstOrNull { it.type == LifePatternType.USUAL_QUIET_LOST && it.hour != null }?.let {
            val h = it.hour!!
            return LifeExperimentOffer(ExperimentType.EVENING_CHECKS, "Keep ${com.riyo.app.domain.behaviour.SrioText.window(h, h + 1)} phone-free for 7 days",
                "A phone-free hour you used to have may come back.", MetricSpec(MetricKind.CHECKS_IN_WINDOW, h, h + 1), it.type)
        }
        p.firstOrNull { it.type == LifePatternType.FRAGMENTED || it.type == LifePatternType.SWITCHING }?.let {
            return LifeExperimentOffer(ExperimentType.FOCUS_WINDOW, "One uninterrupted 45-minute stretch each afternoon",
                "A protected stretch may mean fewer switches in it.", MetricSpec(MetricKind.SWITCHES_IN_WINDOW, 14, 17), it.type)
        }
        return null
    }

    /** "Try for 7 days" is the user's approval: it starts measuring; nothing on the phone changes. */
    fun tryOffer(o: LifeExperimentOffer, onDone: (String) -> Unit) = viewModelScope.launch {
        val (_, problem) = c.change.start(o.type, o.title, o.hypothesis, o.metric, Intervention.SELF_DIRECTED, 7, null, approved = true)
        onDone(problem?.message ?: "Started for 7 days. A bud grows on its branch; Riyo measures before and after. Nothing else changes.")
        refresh()
    }

    // ---- optional inputs (each one tap, reversible) ----
    fun setSteps(on: Boolean) = viewModelScope.launch { c.settings.setStepsEnabled(on); refresh() }
    fun setPlace(latLon: Pair<Double, Double>?) = viewModelScope.launch { c.settings.setLifePlace(latLon?.first, latLon?.second); refresh() }
    fun setBirthYear(y: Int?) = viewModelScope.launch { c.settings.setBirthYear(y); refresh() }
    fun clearLifeHistory(onDone: () -> Unit) = viewModelScope.launch { c.life.clearAll(); refresh(); onDone() }

}
