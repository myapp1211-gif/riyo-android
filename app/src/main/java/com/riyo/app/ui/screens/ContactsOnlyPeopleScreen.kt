package com.riyo.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyo.app.domain.engine.ContactsOnlyCopy
import com.riyo.app.domain.engine.TimerChoice
import com.riyo.app.ui.ContactsOnlyViewModel
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.RiyoViewModels

/** A19 "Choose people". Without the contacts permission it explains and points to Riyo's access screen; it never opens a system dialog. */
@Composable
fun ContactsOnlyPeopleScreen(nav: Nav) {
    val vm: ContactsOnlyViewModel = viewModel(factory = RiyoViewModels.Factory)
    val model by vm.picker.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }
    val actions = object : ContactsOnlyActions {
        override fun switchOn(choice: TimerChoice) {}
        override fun switchOff() {}
        override fun setStarred(on: Boolean) {}
        override fun choosePeople() {}
        override fun openAccess() = nav.to(Routes.ACCESS)
        override fun openDndGuide() {}
        override fun dismissGuide() {}
        override fun add(key: String) { vm.add(key) }
        override fun remove(key: String) { vm.remove(key) }
        override fun search(q: String) = vm.search(q)
    }
    RiyoScaffold(title = ContactsOnlyCopy.CHOOSE, onBack = nav::back) {
        model?.let { m -> item(key = "people") { ContactsOnlyPeopleContent(m, actions) } }
    }
}
