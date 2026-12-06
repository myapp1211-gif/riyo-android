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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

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

/**
 * Signed Lio Stage 1A R7: what the Experience Book and Collections show. Marks point at Moments by uid; the five settings are
 * the stored ones ("Choose dates" is never stored: it lives in [LioViewModel.adHoc] for this visit only).
 */
data class LioCentreUi(
    val loaded: Boolean = false,
    val stars: Set<String> = emptySet(),
    /** (book key, Moment uid). */
    val leftOut: List<Pair<String, String>> = emptyList(),
    val collections: List<com.riyo.app.domain.lio.LioCollection> = emptyList(),
    /** Collection id to its Moments' uids. */
    val members: Map<Long, Set<String>> = emptyMap(),
    val scheduleOn: Boolean = false,
    val cadence: com.riyo.app.domain.lio.Cadence = com.riyo.app.domain.lio.Cadence.MONTHLY,
    val startMonth: Int? = null,
    /** The signed nine-month amendment R2: the stored 9-month anchor year, or none (then 2026 is used and nothing is written). */
    val nineMonthAnchorYear: Int? = null,
    val fallbackTz: String? = null,
) {
    /** The captured fallback zone (EB-Q6e); the phone's zone only until the capture has been written. */
    val fallback: java.time.ZoneId get() = fallbackTz?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() } ?: java.time.ZoneId.systemDefault()
    fun collectionsOf(uid: String): List<com.riyo.app.domain.lio.LioCollection> = collections.filter { uid in members[it.id].orEmpty() }
}

/** The chosen range of "Choose dates" and what was left out of it, for this visit only (C-10 a). */
data class AdHocUi(val range: com.riyo.app.domain.lio.BookPeriod? = null, val leftOut: Set<String> = emptySet())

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

    /** Signed Lio Stage 1A R7: stars, left-out marks, collections and the Experience Book settings. */
    val centre: StateFlow<LioCentreUi> = combine(c.lioCentre.observeStars(), c.lioCentre.observeLeftOut(), c.lioCentre.observeCollections(),
        c.lioCentre.observeMembers(), c.settings.settings) { stars, out, cols, members, s ->
        LioCentreUi(true, stars, out, cols, members, s.ebScheduleEnabled, com.riyo.app.domain.lio.Cadence.of(s.ebCadence), s.ebStartMonth,
            nineMonthAnchorYear = s.ebNineMonthAnchorYear, fallbackTz = s.ebFallbackTz)
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).storageRead(c, "LioViewModel.centre").catch { emit(LioCentreUi(loaded = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LioCentreUi())

    /** C-10 a (OD-08): "Choose dates" and its left-out marks live here only; nothing is written, and a new screen starts empty. */
    private val adHocBook = com.riyo.app.domain.lio.AdHocBook()
    private val adHocState = kotlinx.coroutines.flow.MutableStateFlow(AdHocUi())
    val adHoc: StateFlow<AdHocUi> = adHocState
    private fun publishAdHoc() { adHocState.value = AdHocUi(adHocBook.range, adHocBook.leftOut) }

    init {
        // D1 (S6a): the half-hour look is Lio's own scheduler now (LioScanScheduler, started from MainActivity, only while Riyo
        // is on screen). The Lio page still looks once when it opens, as it did before (cheap; local only).
        viewModelScope.launch { runCatching { c.lio.scan() } }
        // EB-Q6e: the fallback zone is captured once, the first time the Experience Book is read; never changed after that but by you.
        viewModelScope.launch { runCatching { c.lioCentre.captureFallbackOnce(java.time.ZoneId.systemDefault()) } }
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
        c.lio.forget(m.id)?.let { gone ->
            // v1.1: its photo goes with it; Undo puts it back (held in memory, sealed, until then).
            val photo = withContext(Dispatchers.IO) { if (m.uid.isNotBlank()) c.momentPhotos.take(m.uid) else null }
            // #53: and its voice note, the same way.
            val voice = withContext(Dispatchers.IO) { if (m.uid.isNotBlank()) c.momentVoices.take(m.uid) else null }
            onDone { viewModelScope.launch {
                val id = c.lio.restore(gone); c.lio.relinkPeople(id, people)
                if (photo != null) withContext(Dispatchers.IO) { c.momentPhotos.putBack(gone.uid, photo) }
                if (voice != null) withContext(Dispatchers.IO) { c.momentVoices.putBack(gone.uid, voice) }
            } }
        }
    }
    fun forgetAll() = viewModelScope.launch { c.lio.forgetAll(); withContext(Dispatchers.IO) { c.momentPhotos.removeAll(); c.momentVoices.removeAll() } }

    // ---------------------------------------------------------------- Contract v2.3 #53: one voice note per Moment

    /** The uids of the Moments that have a voice note. */
    val voices: kotlinx.coroutines.flow.StateFlow<Set<String>> get() = c.momentVoices.present

    enum class VoiceState { IDLE, RECORDING, SAVING, PLAYING }
    data class Voice(val uid: String? = null, val state: VoiceState = VoiceState.IDLE, val startedAt: Long = 0L, val notKept: Boolean = false, val cantOpen: Boolean = false)
    private val _voice = kotlinx.coroutines.flow.MutableStateFlow(Voice())
    /** What the voice controls show: at most one Moment records or plays at a time. */
    val voice: kotlinx.coroutines.flow.StateFlow<Voice> = _voice
    private var recording: com.riyo.app.service.VoiceNotes.Recording? = null
    private var player: android.media.MediaPlayer? = null

    /** Starts recording for [m] (the screen has already been given the microphone). */
    fun startVoice(m: LioMemory) {
        if (m.uid.isBlank() || recording != null) return
        stopPlaying()
        val r = com.riyo.app.service.VoiceNotes.start(c.appContext, viewModelScope) { viewModelScope.launch { finishVoice() } }
        if (r == null) { _voice.value = Voice(m.uid, notKept = true); return }
        recording = r
        _voice.value = Voice(m.uid, VoiceState.RECORDING, r.startedAt)
    }

    /** Stops recording and keeps it (sealed) as the Moment's voice note, replacing any earlier one. */
    fun finishVoice() = viewModelScope.launch {
        val r = recording ?: return@launch
        recording = null
        val uid = _voice.value.uid ?: return@launch
        _voice.value = _voice.value.copy(state = VoiceState.SAVING)
        val kept = withContext(Dispatchers.IO) { r.finish()?.let { c.momentVoices.put(uid, it) } ?: false }
        _voice.value = Voice(uid, notKept = !kept)
    }

    fun cancelVoice() { recording?.cancel(); recording = null; _voice.value = Voice() }

    fun playVoice(m: LioMemory) = viewModelScope.launch {
        stopPlaying()
        val opened = withContext(Dispatchers.IO) { c.momentVoices.open(m.uid) }
        val audio = (opened as? com.riyo.app.data.repository.MomentVoices.Opened.Ok)?.audio
        val p = audio?.let { com.riyo.app.service.VoiceNotes.play(it) { _voice.value = Voice(m.uid) } }
        if (p == null) { _voice.value = Voice(m.uid, cantOpen = true); return@launch }
        player = p
        _voice.value = Voice(m.uid, VoiceState.PLAYING)
    }

    fun stopPlaying() {
        com.riyo.app.service.VoiceNotes.stop(player); player = null
        if (_voice.value.state == VoiceState.PLAYING) _voice.value = _voice.value.copy(state = VoiceState.IDLE)
    }

    fun removeVoice(m: LioMemory) = viewModelScope.launch { stopPlaying(); withContext(Dispatchers.IO) { c.momentVoices.remove(m.uid) } }

    override fun onCleared() { cancelVoice(); com.riyo.app.service.VoiceNotes.stop(player); player = null; super.onCleared() }

    // ---------------------------------------------------------------- v1.1 Moments bundle: one photo per Moment

    /** The uids of the Moments that have a photo. */
    val photos: kotlinx.coroutines.flow.StateFlow<Set<String>> get() = c.momentPhotos.present
    /** Counts every photo change (a replaced photo is redrawn). */
    val photoChanges: kotlinx.coroutines.flow.StateFlow<Long> get() = c.momentPhotos.changes

    /** The photo you picked becomes this Moment's photo (re-drawn first, see MomentPhotoImport). [onDone]: false = not kept. */
    fun setPhoto(m: LioMemory, uri: android.net.Uri, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = m.uid.isNotBlank() && withContext(Dispatchers.IO) {
            com.riyo.app.service.MomentPhotoImport.prepare(c.appContext, uri)?.let { c.momentPhotos.put(m.uid, it) } ?: false
        }
        onDone(ok)
    }

    fun removePhoto(m: LioMemory) = viewModelScope.launch { withContext(Dispatchers.IO) { c.momentPhotos.remove(m.uid) } }

    /** For showing: null when there is none or it can't be opened now. */
    suspend fun photoBitmap(uid: String, maxSide: Int): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        (c.momentPhotos.open(uid) as? com.riyo.app.data.repository.MomentPhotos.Opened.Ok)?.let { com.riyo.app.service.MomentPhotoImport.bitmap(it.jpeg, maxSide) }
    }

    // ---------------------------------------------------------------- Signed Lio Stage 1A R7: Experience Book and Collections

    fun star(m: LioMemory, on: Boolean) = viewModelScope.launch { c.lioCentre.star(m.uid, on) }
    /** Leave out of the book shown: a stored mark for a period's book; for a chosen range, a mark for this visit only (C-10 a). */
    fun leaveOut(bookKey: String?, m: LioMemory) {
        if (bookKey == null) { adHocBook.leaveOut(m.uid); publishAdHoc() } else viewModelScope.launch { c.lioCentre.leaveOut(bookKey, m.uid) }
    }
    fun bringBack(bookKey: String?, uid: String) {
        if (bookKey == null) { adHocBook.bringBack(uid); publishAdHoc() } else viewModelScope.launch { c.lioCentre.bringBack(bookKey, uid) }
    }
    /** OD-10 "At once": an earlier book's mark is deleted; the Moment is untouched. */
    fun deleteLeftOut(bookKey: String, uid: String) = viewModelScope.launch { c.lioCentre.bringBack(bookKey, uid) }
    /** One of the five stored periods; it also ends a chosen range (which was never stored). */
    fun chooseCadence(p: com.riyo.app.domain.lio.Cadence) { adHocBook.choose(null); publishAdHoc(); viewModelScope.launch { c.lioCentre.setCadence(p) } }
    /** "Choose dates": the range for this visit only; a new range starts with nothing left out. */
    fun chooseDates(p: com.riyo.app.domain.lio.BookPeriod) { adHocBook.choose(p); publishAdHoc() }
    fun setSchedule(on: Boolean) = viewModelScope.launch { c.lioCentre.setSchedule(on) }
    fun setStartMonth(month: Int) = viewModelScope.launch { c.lioCentre.setStartMonth(month) }
    fun chooseFallback(id: String) = viewModelScope.launch { c.lioCentre.chooseFallback(id) }

    /** A new collection; then [uids], if any, are added to it (Add to collection's "New collection"). */
    fun createCollection(name: String, uids: List<String> = emptyList()) = viewModelScope.launch {
        c.lioCentre.create(name)?.let { id -> if (uids.isNotEmpty()) c.lioCentre.add(id, uids) }
    }
    fun renameCollection(id: Long, name: String) = viewModelScope.launch { c.lioCentre.rename(id, name) }
    fun deleteCollection(id: Long) = viewModelScope.launch { c.lioCentre.delete(id) }
    fun reorderCollections(order: List<Long>) = viewModelScope.launch { c.lioCentre.reorder(order) }
    fun addToCollection(id: Long, uids: List<String>) = viewModelScope.launch { c.lioCentre.add(id, uids) }
    fun removeFromCollection(id: Long, uid: String) = viewModelScope.launch { c.lioCentre.remove(id, uid) }

    /**
     * Gate 4 (Lio, RIO contract v2.0 A14): who a Moment involved. Only people you can see in your directory are offered or
     * shown (hidden and deleted people never appear on a Moment). Chosen by you only; Riyo never links anyone itself.
     */
    data class MomentPeople(val choosable: List<com.riyo.app.domain.people.Person> = emptyList(), val links: Map<Long, Set<String>> = emptyMap())
    val momentPeople: StateFlow<MomentPeople> = combine(c.people.observePeople(), c.lio.observePeopleLinks()) { p, l ->
        MomentPeople(com.riyo.app.domain.people.PeopleList.visible(p), l)
    }.storageRead(c, "LioViewModel.momentPeople").catch { emit(MomentPeople()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MomentPeople())
    // ---------------------------------------------------------------- Contract v2.3 #51 (b): sealed letters

    /** [letters]: in opening order; a sealed one carries no words. [unreadable]: letters this phone can't open now (kept, never deleted). */
    data class LettersUi(val loaded: Boolean = false, val letters: List<com.riyo.app.data.repository.SealedLetters.Shown> = emptyList(), val unreadable: Int = 0)

    val letters: StateFlow<LettersUi> = kotlinx.coroutines.flow.combine(c.sealedLetters.changes, todayTicks()) { _, today ->
        c.sealedLetters.shown(today).let { (l, bad) -> LettersUi(true, l, bad) }
    }.flowOn(Dispatchers.IO).storageRead(c, "LioViewModel.letters").catch { emit(LettersUi(loaded = true)) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LettersUi())

    /** Today's date from the screens' shared minute clock, so a letter opens on its day while Lio is on screen. */
    private fun todayTicks() = UiClock.ticks().map { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
        .distinctUntilChanged()

    fun sealLetter(text: String, opensOn: java.time.LocalDate, toPersonUid: String?, notify: Boolean,
                   onDone: (com.riyo.app.data.repository.SealedLetters.Refused?) -> Unit) = viewModelScope.launch {
        val r = withContext(Dispatchers.IO) { c.sealedLetters.seal(text, opensOn, java.time.LocalDate.now(), toPersonUid, notify, System.currentTimeMillis()) }
        onDone(r)
    }
    fun forgetLetter(uid: String) = viewModelScope.launch { withContext(Dispatchers.IO) { c.sealedLetters.forget(uid) } }
    fun setLetterNotify(uid: String, on: Boolean) = viewModelScope.launch { withContext(Dispatchers.IO) { c.sealedLetters.setNotify(uid, on) } }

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
