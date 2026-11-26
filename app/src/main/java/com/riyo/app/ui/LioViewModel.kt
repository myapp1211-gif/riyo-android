package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.Rating
import com.riyo.app.domain.lio.RepeatIntent
import com.riyo.app.domain.lio.Strength
import com.riyo.app.domain.lio.ValueTag
import com.riyo.app.domain.model.EventType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LioUi(
    val loaded: Boolean = false,
    val enabled: Boolean = false,
    val payments: Boolean = true,
    val calendar: Boolean = false,
    val mutedPlaces: Int = 0,
    val open: List<MomentCandidate> = emptyList(),
    val memories: List<LioMemory> = emptyList(),
    /** Home: show the one-time invitation (Lio off, not declined, and the phone has real payments to work from). */
    val offer: Boolean = false,
    /** 2B-lite: your own labels, as reusable chips (Lio only). */
    val labels: List<com.riyo.app.domain.lio.UserLabel> = emptyList(),
)

/** Lio's state and answers, for the Lio page (S6a: Home and Calm Home no longer ask Lio's questions or create this). */
class LioViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<LioUi> = combine(c.lio.observeOpen(), c.lio.observeMemories(), c.settings.settings, c.repository.observeAll(), c.lio.observeLabels()) { open, mems, s, all, labels ->
        val now = System.currentTimeMillis()
        LioUi(true, s.lioEnabled, s.lioPayments, s.lioCalendar, s.noticedDeclined.count { it.startsWith("lio:place:") },
            shownOpen(open, s.lioEnabled), mems,
            offer = !s.lioEnabled && "lio_offer" !in s.noticedDeclined &&
                all.any { !it.isDemo && it.event?.type == EventType.DEBIT && it.event.counterparty != null && now - it.postedAt < 14 * 86_400_000L },
            labels = labels)
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "LioViewModel.ui").catch { emit(LioUi(loaded = true)) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LioUi())

    init {
        // D1 (S6a): the half-hour look is Lio's own scheduler now (LioScanScheduler, started from MainActivity, only while Riyo
        // is on screen). The Lio page still looks once when it opens, as it did before (cheap; local only).
        viewModelScope.launch { runCatching { c.lio.scan() } }
    }

    fun enable(on: Boolean) = viewModelScope.launch { c.settings.setLio(enabled = on); if (on) c.lio.scan() }
    fun declineOffer() = viewModelScope.launch { c.settings.declineNoticed("lio_offer") }
    /** XF-02: no quiet-stretch switch here; its stored setting stays untouched until the registry owner acts. */
    fun setSignals(payments: Boolean? = null, calendar: Boolean? = null) = viewModelScope.launch {
        c.settings.setLio(payments = payments, calendar = calendar); c.lio.scan()
    }
    fun unmutePlaces() = viewModelScope.launch { c.settings.clearNoticed("lio:place:") }

    /**
     * Yes (the guess) or a chosen kind. [onDone] receives the new memory's id, for "How was it?"; it receives null when the
     * repository refused (Lio is off, SA16) or the candidate is no longer open, and the screens then show nothing.
     */
    fun confirm(cand: MomentCandidate, type: ExperienceType, yes: Boolean, onDone: (Long?) -> Unit) = viewModelScope.launch {
        onDone(c.lio.confirm(cand.id, type, if (yes) ConfirmationSource.PROMPT_YES else ConfirmationSource.PROMPT_CHOICE))
    }
    /** [onDone] runs only when the candidate was actually closed; a refusal (Lio is off, SA16) changes nothing and says nothing. */
    fun reject(cand: MomentCandidate, onDone: () -> Unit = {}) = viewModelScope.launch { if (c.lio.reject(cand.id) != null) onDone() }
    /** [onDone] runs only when the candidate was actually ignored; a refusal (Lio is off, SA16) changes nothing and says nothing. */
    fun ignore(cand: MomentCandidate, onDone: (muted: Boolean) -> Unit) = viewModelScope.launch {
        c.lio.ignoreOrNull(cand.id)?.let { muted -> onDone(muted) }
    }
    /** The repository refuses while Lio is off (SA16) and writes nothing; there is nothing to show for a refusal. */
    fun reopen(cand: MomentCandidate) = viewModelScope.launch { c.lio.reopen(cand.id) }

    fun rate(memoryId: Long, r: Rating?) = viewModelScope.launch { c.lio.rate(memoryId, r) }
    fun setRepeat(memoryId: Long, r: RepeatIntent?) = viewModelScope.launch { c.lio.setRepeat(memoryId, r) }
    fun setTags(memoryId: Long, t: Set<ValueTag>) = viewModelScope.launch { c.lio.setTags(memoryId, t) }
    fun setType(memoryId: Long, t: ExperienceType) = viewModelScope.launch { c.lio.setType(memoryId, t) }
    fun setMeaning(memoryId: Long, m: com.riyo.app.domain.lio.MomentMeaning) = viewModelScope.launch { c.lio.setMeaning(memoryId, m) }
    /** Log a moment: USER_CONFIRMED, timed now, kept on this phone. Trio picks it up on its next look. */
    fun log(m: com.riyo.app.domain.lio.MomentMeaning, words: String?, again: RepeatIntent?) = viewModelScope.launch { c.lio.log(m, words, again) }
    fun forget(m: LioMemory, onDone: (undo: () -> Unit) -> Unit) = viewModelScope.launch {
        val people = c.lio.peopleOf(m.id)
        c.lio.forget(m.id)?.let { gone -> onDone { viewModelScope.launch { val id = c.lio.restore(gone); c.lio.relinkPeople(id, people) } } }
    }
    fun forgetAll() = viewModelScope.launch { c.lio.forgetAll() }

    /**
     * Gate 4 (Lio, RIO contract v2.0 A14): who a Moment involved. Only people you can see in your directory are offered or
     * shown (hidden and deleted people never appear on a Moment). Chosen by you only; Riyo never links anyone itself.
     */
    data class MomentPeople(val choosable: List<com.riyo.app.domain.people.Person> = emptyList(), val links: Map<Long, Set<String>> = emptyMap())
    val momentPeople: StateFlow<MomentPeople> = combine(c.people.observePeople(), c.lio.observePeopleLinks()) { p, l ->
        MomentPeople(com.riyo.app.domain.people.PeopleList.visible(p), l)
    }.storageRead(c, "LioViewModel.momentPeople").catch { emit(MomentPeople()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MomentPeople())
    fun linkPerson(memoryId: Long, uid: String, on: Boolean) = viewModelScope.launch { if (on) c.lio.linkPerson(memoryId, uid) else c.lio.unlinkPerson(memoryId, uid) }

    // 2B-lite: all optional (B6); your text is stored and shown in Lio, never analysed (B7).
    fun setTitle(memoryId: Long, title: String?) = viewModelScope.launch { c.lio.setTitle(memoryId, title) }
    fun setDescription(memoryId: Long, text: String?) = viewModelScope.launch { c.lio.setWords(memoryId, text) }
    /** [onDone] gets false when the time is outside the moment's 7-day window or in the future (nothing changed). */
    fun setOccurredAt(memoryId: Long, at: Long, onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(c.lio.setOccurredAt(memoryId, at)) }
    fun addLabel(memoryId: Long, kind: com.riyo.app.domain.lio.LabelKind, text: String) = viewModelScope.launch { c.lio.setLabel(memoryId, kind, text) }
    fun useLabel(memoryId: Long, labelId: Long) = viewModelScope.launch { c.lio.useLabel(memoryId, labelId) }
    fun clearLabel(memoryId: Long, kind: com.riyo.app.domain.lio.LabelKind) = viewModelScope.launch { c.lio.clearLabel(memoryId, kind) }
    fun deleteLabel(labelId: Long) = viewModelScope.launch { c.lio.deleteLabel(labelId) }

    companion object {
        /**
         * S10-1 (a): the open candidates the Lio page may ask about (S6a: only the Lio page asks). While Lio is off there are
         * none, so the Lio page shows no Yes / No / Ignore prompt. Only what is shown changes: nothing is deleted, and turning Lio back on
         * shows them again (unless the scan's own expiry has closed them meanwhile, as before).
         */
        internal fun shownOpen(open: List<MomentCandidate>, lioEnabled: Boolean): List<MomentCandidate> =
            if (lioEnabled) open.filter { it.strength != Strength.FILTERED } else emptyList()
    }
}
