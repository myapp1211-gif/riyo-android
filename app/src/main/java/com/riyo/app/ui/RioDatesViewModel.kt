package com.riyo.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentView
import com.riyo.app.ui.people.RioBoundary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

/** Rio N-02, Birthdays and dates. [upcoming]: every remembered day in the year ahead, as the Rio tab reads it. */
data class RioDatesUi(val loaded: Boolean = false, val upcoming: List<MomentView> = emptyList())

/**
 * Rio N-02 (signed freeze S-2 a: it reads days as the Rio tab does, no new cross-domain read): the people directory and the
 * remembered days only, through the Rio tab's one read point ([RioBoundary.rioTabMoments]), so a hidden person's days are
 * left out here too. It reads nothing else: no Contacts (they are read only when the Rio tab opens), no Moments, no
 * relationship words. It writes nothing.
 */
class RioDatesViewModel(private val c: AppContainer) : ViewModel() {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    val ui: StateFlow<RioDatesUi> = combine(c.people.observePeople(), c.people.observeMoments()) { people, moments ->
        RioDatesUi(loaded = true, upcoming = LifeMoments.upcoming(people, RioBoundary.rioTabMoments(people, moments), LocalDate.now(zone)))
    }.storageRead(c, "RioDatesViewModel.ui").flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RioDatesUi())
}
