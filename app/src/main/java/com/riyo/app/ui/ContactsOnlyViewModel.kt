package com.riyo.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.riyo.app.AppContainer
import com.riyo.app.data.repository.AllowedContacts
import com.riyo.app.data.repository.ResolvedContact
import com.riyo.app.domain.engine.ContactsOnly
import com.riyo.app.domain.engine.ContactsOnlyState
import com.riyo.app.domain.engine.TimerChoice
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.service.ContactsOnlyController
import com.riyo.app.ui.screens.ContactsOnlyCardModel
import com.riyo.app.ui.screens.PersonStatus
import com.riyo.app.ui.screens.PickerModel
import com.riyo.app.ui.screens.PickerRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** A19: the card on the modes screen and the "Choose people" screen. Reads the stored setting; every change goes through [ContactsOnlyController]. */
class ContactsOnlyViewModel(private val c: AppContainer) : ViewModel() {
    private val controller = ContactsOnlyController(c)
    private val tick = MutableStateFlow(0)
    private val refusal = MutableStateFlow<ContactsOnly.Block?>(null)
    private val query = MutableStateFlow("")
    private val results = MutableStateFlow<List<ResolvedContact>>(emptyList())
    private val health = MutableStateFlow<ContactsOnlyState?>(null)
    private val notice = MutableStateFlow<String?>(null)

    private fun permission() = ContextCompat.checkSelfPermission(c.appContext, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Call when the screen is shown or resumed: revocation is noticed here too, and the state is read again. */
    fun refresh() = viewModelScope.launch {
        withContext(Dispatchers.IO) { c.allowed.noticeRevocation() }
        health.value = runCatching { controller.state() }.getOrNull()
        tick.value++
    }

    val card: StateFlow<ContactsOnlyCardModel?> = combine(c.settings.settings, refusal, health, tick) { s, r, h, _ ->
        val now = System.currentTimeMillis()
        val state = if (s.contactsOnly.isOn(now)) (h?.takeIf { it != ContactsOnlyState.Off } ?: ContactsOnlyState.On(s.contactsOnly.untilAt)) else ContactsOnlyState.Off
        ContactsOnlyCardModel(state, ZoneId.systemDefault(), s.contactsOnly.includeStarred, s.allowedContacts.size, TimerChoice.DEFAULT,
            guideVisible = s.contactsOnly.isOn(now) && !s.contactsOnlyGuideSeen, refusal = r, permissionGranted = permission())
    }.storageRead(c, "ContactsOnlyViewModel.card").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val picker: StateFlow<PickerModel?> = combine(c.settings.settings, c.repository.observeRules(), query, results, notice) { s, rules, q, found, note ->
        fun muted(name: String) = rules.any { it.action == RuleAction.MUTE && it.scope == RuleScope.SENDER && it.sender.equals(name, ignoreCase = true) }
        val missing = c.allowed.missingKeys()
        val live = c.allowed.resolvedNames()
        val chosen = s.allowedContacts.map { p ->
            val name = live[p.key] ?: p.name
            PickerRow(p.key, name, if (p.key in missing) PersonStatus.MISSING else PersonStatus.ALLOWED, muted(name), found.count { AllowedContacts.norm(it.name) == AllowedContacts.norm(name) }.coerceAtLeast(1))
        }
        val keys = s.allowedContacts.map { it.key }.toSet()
        val rows = found.filter { it.key !in keys }.map { r ->
            PickerRow(r.key, r.name, PersonStatus.NOT_ALLOWED, muted(r.name), found.count { AllowedContacts.norm(it.name) == AllowedContacts.norm(r.name) })
        }
        PickerModel(s.hideNames, permission(), s.allowedContacts.size, q, chosen, rows, note)
    }.storageRead(c, "ContactsOnlyViewModel.picker").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun switchOn(choice: TimerChoice) = viewModelScope.launch { refusal.value = controller.switchOn(choice); refresh() }
    fun switchOff() = viewModelScope.launch { controller.switchOff(); refusal.value = null; refresh() }
    fun setStarred(on: Boolean) = viewModelScope.launch {
        c.settings.setContactsOnlyStarred(on)
        val s = c.settings.current()
        if (s.contactsOnly.isOn(System.currentTimeMillis())) c.allowed.ensureFresh(s.allowedContacts, on)
    }
    fun add(key: String) = viewModelScope.launch {
        val hit = results.value.firstOrNull { it.key == key } ?: return@launch
        val result = c.settings.addAllowedContact(key, hit.name)
        notice.value = if (result == com.riyo.app.data.prefs.AllowedAdd.LIMIT_REACHED) com.riyo.app.domain.engine.ContactsOnlyCopy.LIMIT_REACHED else null
        c.settings.current().let { c.allowed.ensureFresh(it.allowedContacts, it.contactsOnly.includeStarred) }
        tick.value++
    }
    fun remove(key: String) = viewModelScope.launch {
        c.settings.removeAllowedContact(key)
        c.settings.current().let { c.allowed.ensureFresh(it.allowedContacts, it.contactsOnly.includeStarred) }
        tick.value++
    }
    fun search(q: String) {
        query.value = q
        viewModelScope.launch { results.value = withContext(Dispatchers.IO) { runCatching { c.contactsSource.search(q, 30) }.getOrDefault(emptyList()) } }
    }
    fun dismissGuide() = viewModelScope.launch { c.settings.markContactsOnlyGuideSeen() }
}
