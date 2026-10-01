package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentCandidate
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.MomentView
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonCandidate
import com.riyo.app.domain.people.Relationship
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
    val people: List<Person> = emptyList(),
    val moments: List<LifeMoment> = emptyList(),
    /** Every remembered moment ahead (a year), with full names: this screen is opened on purpose. */
    val upcoming: List<MomentView> = emptyList(),
    val found: List<MomentCandidate> = emptyList(),
    val seen: List<PersonCandidate> = emptyList(),
    /** personId → days heard from in the last 14 (counts only). */
    val heard: Map<Long, Int> = emptyMap(),
    val contactsPermitted: Boolean = false,
    val today: LocalDate = LocalDate.now(),
)

/** Life 4A: People in your life, the year of moments, what Riyo found, and "Tell Riyo". */
class PeopleViewModel(private val c: AppContainer) : ViewModel() {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val found = MutableStateFlow<List<com.riyo.app.domain.people.ContactEvent>>(emptyList())
    private val permitted = MutableStateFlow(c.people.contactsPermitted())
    private val salt = MutableStateFlow("")

    val ui: StateFlow<PeopleUi> = combine(
        c.people.observePeople(), c.people.observeMoments(), c.ledger.observeSourceDays(31), c.settings.settings,
        combine(found, permitted, salt) { f, p, s -> Triple(f, p, s) },
    ) { people, moments, sources, prefs, (events, ok, s) ->
        val today = LocalDate.now(zone)
        PeopleUi(
            loaded = true, people = people, moments = moments,
            upcoming = LifeMoments.upcoming(people, moments, today),
            found = if (s.isEmpty()) emptyList() else LifeMoments.candidates(events, people, moments, prefs.noticedDeclined, s, today),
            seen = if (s.isEmpty()) emptyList() else LifeMoments.seen(sources, people, prefs.noticedDeclined, s, today),
            heard = people.mapNotNull { p -> LifeMoments.heardFrom(p, sources, today)?.let { p.id to it } }.toMap(),
            contactsPermitted = ok, today = today,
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

    /** "Tell Riyo": saves the moment (and the person if new). [onDone] gets an undo. */
    fun remember(p: MomentParser.Parsed, rel: Relationship, onDone: (undo: () -> Unit) -> Unit) = viewModelScope.launch {
        val (personId, momentId, created) = c.people.remember(p, rel)
        onDone { viewModelScope.launch { if (created && personId != null) c.people.deletePerson(personId) else c.people.deleteMoment(momentId) } }
    }

    fun remember(cand: MomentCandidate, rel: Relationship, onDone: (undo: () -> Unit) -> Unit) = viewModelScope.launch {
        val (personId, momentId, created) = c.people.remember(cand, rel)
        onDone { viewModelScope.launch { if (created) c.people.deletePerson(personId) else c.people.deleteMoment(momentId) } }
    }

    fun remember(cand: PersonCandidate, rel: Relationship, onDone: (undo: () -> Unit) -> Unit) = viewModelScope.launch {
        val id = c.people.remember(cand, rel)
        onDone { viewModelScope.launch { c.people.deletePerson(id) } }
    }

    fun decline(key: String) = viewModelScope.launch { c.people.decline(key) }

    fun update(p: Person) = viewModelScope.launch { c.people.updatePerson(p) }

    fun delete(p: Person, onDone: (undo: () -> Unit) -> Unit) = viewModelScope.launch {
        val theirs = c.people.moments().filter { it.personId == p.id }
        c.people.deletePerson(p.id)
        onDone { viewModelScope.launch { c.people.restore(p, theirs) } }
    }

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

    /** Link a person to a contact chosen in the system picker (no permission needed for that one contact). */
    fun link(p: Person, uri: android.net.Uri) = viewModelScope.launch {
        c.people.resolvePicked(uri)?.let { (key, _) -> c.people.updatePerson(p.copy(contactKey = key)) }
    }

    suspend fun phone(p: Person): String? = p.contactKey?.let { c.people.phone(it) }
}
