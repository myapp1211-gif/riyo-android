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
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.RioCircle
import com.riyo.app.domain.rio.RioCircleLayout
import com.riyo.app.domain.rio.Season
import com.riyo.app.domain.rio.SuggestionSetting
import com.riyo.app.ui.people.RioBoundary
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
    /**
     * Every remembered moment ahead (a year), with full names: this screen is opened on purpose. Hidden people's days are
     * left out (FD-1 c); they stay on Home, in the day-of alert and on that person's own sheet (which reads [moments]).
     */
    val upcoming: List<MomentView> = emptyList(),
    val found: List<MomentCandidate> = emptyList(),
    val contactsPermitted: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    /** RIO: relationship context by Person uid (user-authored only). */
    val context: Map<String, RelationshipContext> = emptyMap(),
    /** RIO: your Relationship Intentions (literal text), each about one or more people. */
    val intentions: List<com.riyo.app.domain.rio.RelationshipIntention> = emptyList(),
    /**
     * Lio: which people have at least one Moment linked to them. Only uids: no Moment title, description or text, id or count
     * is carried here (owner CC-2). It only decides whether "Also delete the Moments only they were part of" is offered.
     */
    val peopleWithMoments: Set<String> = emptySet(),
    /** RIO Rituals (passive relationship context, never tasks). */
    val rituals: List<com.riyo.app.domain.rio.Ritual> = emptyList(),
    /** AN-2: whether the quiet "Coming up" may appear at all (Settings; default on). */
    val comingUpOn: Boolean = true,
    /** P3-G1: the global "Relationship suggestions" switch (Settings; default OFF). */
    val suggestionsOn: Boolean = false,
    /** P3-G1: your "Not now" / "Not from this" choices (the only stored part of a suggestion). */
    val suppressions: List<com.riyo.app.domain.rio.SuggestionSuppression> = emptyList(),
    /** "Hide names" (Settings): a hidden person is not named on another person's detail (owner Q3). */
    val hideNames: Boolean = false,
    /**
     * Signed RIO Amendment A: your circles, after the Rio tab's boundary (sealed members already dropped; every circle kept).
     * Screens show only who [shownMembers] gives; no count of anything is carried.
     */
    val circles: List<RioCircle> = emptyList(),
) {
    /** The People Directory: alphabetical by name only, hidden people apart. */
    val visible: List<Person> get() = PeopleList.visible(people)

    /** A circle's members who are listed (active and not hidden), A to Z. */
    fun shownMembers(circle: RioCircle): List<Person> = RioBoundary.shownMembers(circle, people)

    /** The circles [person] is in, A to Z (their own page, hidden people included: C-Q7). */
    fun circlesOf(person: Person): List<RioCircle> = RioCircleLayout.aToZ(circles.filter { person.uid.isNotBlank() && person.uid in it.memberUids })
}

/**
 * The Rio tab (owner decision F2): the Core People Directory, the dates you remember (Lio), what Riyo found in Contacts,
 * "Tell Riyo", and each person's detail with their RIO relationship context.
 *
 * Rio N-03: People and Add someone use this same view model (the Rio tab's one read point for people and their relationship
 * context) with [readsContacts] false, so opening them never reads Contacts; only the Rio tab does, as before.
 */
class PeopleViewModel(private val c: AppContainer, private val readsContacts: Boolean = true) : ViewModel() {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val found = MutableStateFlow<List<com.riyo.app.domain.people.ContactEvent>>(emptyList())
    private val permitted = MutableStateFlow(c.people.contactsPermitted())
    private val salt = MutableStateFlow("")

    val ui: StateFlow<PeopleUi> = combine(
        // RIO contract v2.0: People reads no Dio data (no notification senders, no "heard from").
        c.people.observePeople(), c.people.observeMoments(), c.settings.settings,
        combine(c.relationships.observe(), c.relationships.observeIntentions(), c.lio.observePeopleLinks(), c.relationships.observeRituals()) { ctx, ints, links, rituals ->
            RioState(ctx, ints, links, rituals)
        }.let { rio -> combine(rio, c.relationships.observeSuggestionSuppressions()) { r, sup -> r.copy(suppressions = sup) } }
            // Signed RIO Amendment A: the circles join the same RIO read (the top-level combine stays at five flows).
            .let { rio -> combine(rio, c.relationships.observeCircles()) { r, circles -> r.copy(circles = circles) } },
        combine(found, permitted, salt) { f, p, s -> Triple(f, p, s) },
    ) { people, moments, prefs, rio, (events, ok, s) ->
        val today = LocalDate.now(zone)
        // Sealed people leave RIO state here (the consumer boundary): a shared record keeps its survivor, the sealed one is absent.
        val active = people.mapTo(HashSet()) { it.uid }
        val read = RioBoundary.forActivePeople(active, rio.context, rio.intentions, rio.rituals, rio.suppressions, rio.circles)
        PeopleUi(
            loaded = true, people = people, moments = moments,
            upcoming = LifeMoments.upcoming(people, RioBoundary.rioTabMoments(people, moments), today),
            found = if (s.isEmpty()) emptyList() else LifeMoments.candidates(events, people, moments, prefs.noticedDeclined, s, today),
            contactsPermitted = ok, today = today, context = read.context, intentions = read.intentions, peopleWithMoments = RioBoundary.peopleWithMoments(rio.momentLinks, active),
            rituals = read.rituals, comingUpOn = prefs.ritualsComingUp,
            suggestionsOn = prefs.relationshipSuggestions, suppressions = read.suppressions, hideNames = prefs.hideNames,
            circles = read.circles,
        )
    }.storageRead(c, "PeopleViewModel.ui").flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeopleUi())

    init {
        viewModelScope.launch { salt.value = c.reads.read("PeopleViewModel.salt", { return@launch }) { c.people.salt() } }
        if (readsContacts) refreshContacts()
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
        val (_, momentId, created) = c.people.remember(p)
        onDone(if (created) null else ({ viewModelScope.launch { c.people.deleteMoment(momentId) } }))
    }

    fun remember(cand: MomentCandidate, onDone: (undo: (() -> Unit)?) -> Unit) = viewModelScope.launch {
        val (_, momentId, created) = c.people.remember(cand)
        onDone(if (created) null else ({ viewModelScope.launch { c.people.deleteMoment(momentId) } }))
    }

    fun decline(key: String) = viewModelScope.launch { c.people.decline(key) }

    fun update(p: Person) = viewModelScope.launch { c.people.updatePerson(p) }

    /**
     * Rio N-03, Add someone: "Add {name}" (step 4) is the one place anything is saved. In one transaction: the person, by name
     * only (the shipped addPerson: the name rule, made by you, no legacy label); their labels in the order added (the shipped
     * addRelationshipLabel: each cleaned, up to 3, a repeat refused quietly); and the day, if one was read, for that person (as
     * a person page adds one). [onDone] gets the new person's id. Nothing else is written: making a person never puts them in a
     * circle (a separate step).
     */
    fun addSomeone(name: String, labels: List<String>, day: MomentParser.Parsed?, onDone: (Long) -> Unit) = viewModelScope.launch {
        val id = c.people.inOneWrite {
            val pid = c.people.addPerson(Person(name = name))
            val uid = c.people.people().first { it.id == pid }.uid
            labels.forEach { text -> c.relationships.addRelationshipLabel(uid, text) }
            day?.let { d -> c.people.addMoment(LifeMoment(personId = pid, kind = d.kind, title = d.title, month = d.month, day = d.day, year = d.year, recurring = d.recurring)) }
            pid
        }
        onDone(id)
    }

    // ---------------------------------------------------------------- Core: identity

    fun setHidden(p: Person, hidden: Boolean) = viewModelScope.launch { c.people.setHidden(p.id, hidden) }

    /** Gate 7A: only on the user's tap ("Use as context"). The note moves into RIO word for word; nothing else changes. */
    fun useNoteAsContext(p: Person, onDone: (com.riyo.app.data.repository.PeopleRepository.UseNoteResult) -> Unit) =
        viewModelScope.launch { onDone(c.people.useNoteAsContext(p.id)) }

    /** Sealed at once, cleaned up 7 days later. No undo (RIO contract v2.0 #40). */
    fun delete(p: Person, alsoMoments: Boolean = false) = viewModelScope.launch {
        // Locked §5: Moments only they were part of are forgotten now, when you ask; shared Moments are never deleted.
        if (alsoMoments && p.uid.isNotBlank()) {
            val gone = ArrayList<String>()
            c.lio.forgetMomentsOnlyWith(p.uid, gone)
            gone.forEach { c.momentPhotos.remove(it) }      // v1.1: a forgotten Moment's photo goes with it
            gone.forEach { c.momentVoices.remove(it) }      // #53: and its voice note
        }
        c.people.deletePerson(p.id)
    }

    // ---------------------------------------------------------------- RIO: relationship context (user actions only)

    // Signed RIO Amendment B, labels part: up to 3 labels in the order added. A refused action (a fourth label, a label they
    // already have) changes nothing and says nothing (owner MQ-3, "refused quietly").
    fun addRelationshipLabel(p: Person, text: String) = rio(p) { c.relationships.addRelationshipLabel(it, text) }
    fun editRelationshipLabel(p: Person, position: Int, text: String) = rio(p) { c.relationships.editRelationshipLabel(it, position, text) }
    fun removeRelationshipLabel(p: Person, position: Int, text: String) = rio(p) { c.relationships.removeRelationshipLabel(it, position, text) }
    fun setContextNote(p: Person, note: String?) = rio(p) { c.relationships.setNote(it, note) }
    fun setSeason(p: Person, season: Season?) = rio(p) { c.relationships.setSeason(it, season) }
    fun setSuggestions(p: Person, setting: SuggestionSetting, until: LocalDate? = null) = rio(p) { c.relationships.setSuggestions(it, setting, until) }
    /** [onResult] is false when nothing was removed (the screen then says so: never a silent no-op). */
    fun removeContext(p: Person, onResult: (Boolean) -> Unit) = viewModelScope.launch { onResult(p.uid.isNotBlank() && c.relationships.removeContext(p.uid)) }

    // RIO: Relationship Intentions (your words, literally; never tasks, streaks or progress)
    fun addIntention(p: Person, text: String) = rio(p) { c.relationships.addIntention(text, setOf(it)) }
    fun editIntention(id: Long, text: String) = viewModelScope.launch { c.relationships.editIntention(id, text) }
    fun setArchived(id: Long, archived: Boolean) = viewModelScope.launch { c.relationships.setArchived(id, archived) }
    fun deleteIntention(id: Long) = viewModelScope.launch { c.relationships.deleteIntention(id) }
    fun shareIntention(id: Long, with: Person, on: Boolean) = viewModelScope.launch {
        if (on) c.relationships.linkIntention(id, with.uid) else c.relationships.unlinkIntention(id, with.uid)
    }

    // RIO Rituals (docs/RIO_RITUALS_CONTRACT.md): your words and rhythm only. No completion, check-off or tracking exists.
    fun addRitual(p: Person, text: String, rhythm: com.riyo.app.domain.rio.RitualRhythmChoice) = rio(p) { c.relationships.addRitual(text, setOf(it), rhythm) }
    fun editRitualText(id: Long, text: String) = viewModelScope.launch { c.relationships.editRitualText(id, text) }
    fun setRitualRhythm(id: Long, rhythm: com.riyo.app.domain.rio.RitualRhythmChoice) = viewModelScope.launch { c.relationships.setRitualRhythm(id, rhythm) }
    fun setRitualArchived(id: Long, archived: Boolean) = viewModelScope.launch { c.relationships.setRitualArchived(id, archived) }
    fun deleteRitual(id: Long) = viewModelScope.launch { c.relationships.deleteRitual(id) }
    fun shareRitual(id: Long, with: Person, on: Boolean) = viewModelScope.launch {
        if (on) c.relationships.shareRitual(id, with.uid) else c.relationships.unshareRitual(id, with.uid)
    }


    // P3-G1: Relationship Suggestions. Only your own choices are written; the suggestion itself is computed, never stored.
    /** "Not now": that suggestion stays back for 7 days and may return on day 7 (P3-D66/67). No early undo (P3-D68). */
    fun notNow(r: com.riyo.app.domain.rio.IntentionRecall) = viewModelScope.launch {
        c.relationships.notNow(r.personUid, r.intentionUid, LocalDate.now(zone))
    }
    /** "Not from this": this Intention stops surfacing for this person until you undo it. */
    fun notFromThis(r: com.riyo.app.domain.rio.IntentionRecall) = viewModelScope.launch { c.relationships.notFromThis(r.personUid, r.intentionUid) }
    fun undoNotFromThis(p: Person, i: com.riyo.app.domain.rio.RelationshipIntention) = viewModelScope.launch {
        if (p.uid.isNotBlank()) c.relationships.undoNotFromThis(p.uid, i.uid)
    }
    private fun rio(p: Person, write: suspend (String) -> Unit) = viewModelScope.launch { if (p.uid.isNotBlank()) write(p.uid) }

    // ---------------------------------------------------------------- RIO: circles (signed Amendment A; your taps only)
    // Each is one user action and one row (Delete: one circle and its memberships). When the store says no (nothing applied, or
    // the write failed and was rolled back), [onFailed] runs on the main thread and the screen says so (W-C37 / W-C38): never a
    // silent no-op. Circles are reached only through c.relationships.

    fun makeCircle(name: String, onDone: () -> Unit, onFailed: () -> Unit) = circleWrite({ c.relationships.makeCircle(name) }, onDone, onFailed)
    fun renameCircle(circle: RioCircle, name: String, onDone: () -> Unit, onFailed: () -> Unit) =
        circleWrite({ c.relationships.renameCircle(circle.uid, name) }, onDone, onFailed)
    fun moveCircle(circle: RioCircle, place: Int, onDone: () -> Unit, onFailed: () -> Unit) =
        circleWrite({ c.relationships.moveCircle(circle.uid, place) }, onDone, onFailed)
    fun deleteCircle(circle: RioCircle, onDone: () -> Unit, onFailed: () -> Unit) = circleWrite({ c.relationships.deleteCircle(circle.uid) }, onDone, onFailed)
    /** A tick ([on] true) or an untick in the picker or on "Circles for {name}": one membership row. */
    fun setInCircle(circle: RioCircle, person: Person, on: Boolean, onFailed: () -> Unit) = circleWrite({
        if (on) c.relationships.addToCircle(circle.uid, person.uid) else c.relationships.removeFromCircle(circle.uid, person.uid)
    }, {}, onFailed)

    private fun circleWrite(write: suspend () -> Boolean, onDone: () -> Unit, onFailed: () -> Unit) = viewModelScope.launch {
        if (write()) onDone() else onFailed()
    }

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

private data class RioState(
    val context: Map<String, RelationshipContext>,
    val intentions: List<com.riyo.app.domain.rio.RelationshipIntention>,
    /** memoryId to the ACTIVE people linked (uids only). */
    val momentLinks: Map<Long, Set<String>>,
    val rituals: List<com.riyo.app.domain.rio.Ritual>,
    val suppressions: List<com.riyo.app.domain.rio.SuggestionSuppression> = emptyList(),
    val circles: List<RioCircle> = emptyList(),
)
