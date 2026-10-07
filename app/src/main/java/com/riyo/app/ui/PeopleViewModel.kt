package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentCandidate
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.MomentView
import com.riyo.app.domain.people.PeopleList
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.Relationship
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.Season
import com.riyo.app.domain.rio.SuggestionSetting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class PeopleUi(
    val loaded: Boolean = false,
    /** Every ACTIVE person (hidden included: Person Detail and Settings need them); lists use [visible]. */
    val people: List<Person> = emptyList(),
    val moments: List<LifeMoment> = emptyList(),
    /** Every remembered moment ahead (a year), with full names: this screen is opened on purpose. */
    val upcoming: List<MomentView> = emptyList(),
    val found: List<MomentCandidate> = emptyList(),
    val contactsPermitted: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    /** RIO: relationship context by Person uid (user-authored only). */
    val context: Map<String, RelationshipContext> = emptyMap(),
) {
    /** The People Directory: alphabetical by name only, hidden people apart. */
    val visible: List<Person> get() = PeopleList.visible(people)
}

/**
 * The Rio tab (owner decision F2): the Core People Directory, the dates you remember (Lio), what Riyo found in Contacts,
 * "Tell Riyo", and each person's detail with their RIO relationship context.
 */
class PeopleViewModel(private val c: AppContainer) : ViewModel() {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val found = MutableStateFlow<List<com.riyo.app.domain.people.ContactEvent>>(emptyList())
    private val permitted = MutableStateFlow(c.people.contactsPermitted())
    private val salt = MutableStateFlow("")

    val ui: StateFlow<PeopleUi> = combine(
        // RIO contract v2.0: People reads no Dio data (no notification senders, no "heard from").
        c.people.observePeople(), c.people.observeMoments(), c.settings.settings, c.relationships.observe(),
        combine(found, permitted, salt) { f, p, s -> Triple(f, p, s) },
    ) { people, moments, prefs, context, (events, ok, s) ->
        val today = LocalDate.now(zone)
        PeopleUi(
            loaded = true, people = people, moments = moments,
            upcoming = LifeMoments.upcoming(people, moments, today),
            found = if (s.isEmpty()) emptyList() else LifeMoments.candidates(events, people, moments, prefs.noticedDeclined, s, today),
            contactsPermitted = ok, today = today, context = context,
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeopleUi())

    init {
        viewModelScope.launch { salt.value = c.people.salt() }
        refreshContacts()
    }

    /** Contacts are read when People opens and the permission is granted, or right after it's granted. Never in the background. */
    fun refreshContacts() = viewModelScope.launch {
        permitted.value = c.people.contactsPermitted()
        found.value = if (permitted.value) c.people.contactEvents() else emptyList()
    }

    fun preview(text: String): MomentParser.Result = MomentParser.parse(text, LocalDate.now(zone))

    /**
     * "Tell Riyo": saves the date (and the person, by name only, if new: D-18, nothing is guessed from the name).
     * [onDone] gets an undo only when the person already existed (the date is removed); a new person is removed from
     * their own sheet, like anyone else.
     */
    fun remember(p: MomentParser.Parsed, onDone: (undo: (() -> Unit)?) -> Unit) = viewModelScope.launch {
        val (_, momentId, created) = c.people.remember(p, Relationship.OTHER)
        onDone(if (created) null else ({ viewModelScope.launch { c.people.deleteMoment(momentId) } }))
    }

    fun remember(cand: MomentCandidate, onDone: (undo: (() -> Unit)?) -> Unit) = viewModelScope.launch {
        val (_, momentId, created) = c.people.remember(cand, Relationship.OTHER)
        onDone(if (created) null else ({ viewModelScope.launch { c.people.deleteMoment(momentId) } }))
    }

    fun decline(key: String) = viewModelScope.launch { c.people.decline(key) }

    fun update(p: Person) = viewModelScope.launch { c.people.updatePerson(p) }

    // ---------------------------------------------------------------- Core: identity

    fun setHidden(p: Person, hidden: Boolean) = viewModelScope.launch { c.people.setHidden(p.id, hidden) }

    /** Sealed at once, cleaned up 7 days later. No undo (RIO contract v2.0 #40). */
    fun delete(p: Person) = viewModelScope.launch { c.people.deletePerson(p.id) }

    // ---------------------------------------------------------------- RIO: relationship context (user actions only)

    fun setRelationshipLabel(p: Person, label: String?) = rio(p) { c.relationships.setRelationshipLabel(it, label) }
    fun setContextNote(p: Person, note: String?) = rio(p) { c.relationships.setNote(it, note) }
    fun setSeason(p: Person, season: Season?) = rio(p) { c.relationships.setSeason(it, season) }
    fun setSuggestions(p: Person, setting: SuggestionSetting, until: LocalDate? = null) = rio(p) { c.relationships.setSuggestions(it, setting, until) }
    fun removeContext(p: Person) = rio(p) { c.relationships.removeContext(it) }

    private fun rio(p: Person, write: suspend (String) -> Unit) = viewModelScope.launch { if (p.uid.isNotBlank()) write(p.uid) }

    // ---------------------------------------------------------------- Lio: remembered dates

    /** A moment for someone already in People, from a few words ("birthday 14 Nov"). */
    fun addFor(p: Person, text: String): MomentParser.Result {
        val r = MomentParser.parse("${p.name}'s $text", LocalDate.now(zone))
        if (r is MomentParser.Parsed) viewModelScope.launch { c.people.addMoment(LifeMoment(personId = p.id, kind = r.kind, title = r.title, month = r.month, day = r.day, year = r.year, recurring = r.recurring)) }
        return r
    }

    fun setRemind(m: LifeMoment, on: Boolean) = viewModelScope.launch { c.people.updateMoment(m.copy(remind = on)) }

    fun deleteMoment(m: LifeMoment, onDone: (undo: () -> Unit) -> Unit) = viewModelScope.launch {
        c.people.deleteMoment(m.id)
        onDone { viewModelScope.launch { c.people.restoreMoment(m) } }
    }
}
