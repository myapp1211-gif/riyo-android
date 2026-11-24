package com.riyo.app.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.lio.MomentMeaning
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.RitualRhythmChoice
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.people.alsoNames
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * RIO A-D, validated through the real PeopleViewModel (its combine) and the real Person Detail screen (owner rulings of
 * 4 Nov 2026): sealed people leave RIO state, a shared record keeps its survivor, hidden participants read "A person",
 * and Person Detail shows no Moment title or text while the delete toggle still works.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RioPeopleViewModelUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    private class Seed(val amma: Person, val hid: Person, val sealed: Person, val sharedI: Long, val ownSealedI: Long, val sharedR: Long, val moment: Long)

    private fun seed(): Seed {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        return runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.settings.setHideNames(false); c.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            val now = System.currentTimeMillis()
            suspend fun add(n: String) = c.people.addPerson(Person(name = n), now).let { id -> c.people.people().single { it.id == id } }
            val amma = add("Amma"); val hid = add("Quietone"); val sealed = add("Zedsealed")
            c.people.setHidden(hid.id, true, now)
            val sharedI = c.relationships.addIntention("A trip together", setOf(amma.uid, sealed.uid), now)!!
            val ownSealedI = c.relationships.addIntention("Sealed only intention", setOf(sealed.uid), now)!!
            val sharedR = c.relationships.addRitual("Sunday call", setOf(amma.uid, sealed.uid, hid.uid), RitualRhythmChoice.Weekly(7), now)!!
            c.relationships.setRelationshipLabel(sealed.uid, "SealedLabel", now)
            c.relationships.setRelationshipLabel(amma.uid, "Friend", now)
            val m = c.lio.log(MomentMeaning.CONNECTION, "PRIVATE MOMENT TEXT")
            c.lio.setTitle(m, "PRIVATE MOMENT TITLE")
            c.lio.linkPerson(m, amma.uid); c.lio.linkPerson(m, sealed.uid)
            c.people.deletePerson(sealed.id, now)
            Seed(amma, hid, sealed, sharedI, ownSealedI, sharedR, m)
        }
    }

    @Test fun viewModel_sealedLeavesRioState_sharedRecordKeepsItsSurvivor_hiddenIsAPerson_noMomentTextInState() {
        val s = seed()
        val vm = PeopleViewModel(app.container)
        val job = CoroutineScope(Dispatchers.Default).launch { vm.ui.collect { } }
        compose.waitUntil(20_000) { vm.ui.value.loaded && vm.ui.value.people.size == 2 && vm.ui.value.intentions.isNotEmpty() }
        val ui = vm.ui.value
        assertEquals(listOf(s.sharedI), ui.intentions.map { it.id })
        assertEquals("the sealed participant is absent from the shared Intention", setOf(s.amma.uid), ui.intentions.single().personUids)
        assertFalse(ui.intentions.any { it.id == s.ownSealedI })
        assertEquals(listOf(s.sharedR), ui.rituals.map { it.id })
        assertEquals(setOf(s.amma.uid, s.hid.uid), ui.rituals.single().personUids)
        assertEquals("the sealed person's context is unreadable, a visible one's stays", setOf(s.amma.uid), ui.context.keys)
        assertEquals(setOf(s.amma.uid), ui.peopleWithMoments)
        assertEquals("hidden is 'A person' with Hide names OFF", listOf("A person"), alsoNames(ui, ui.rituals.single().personUids, s.amma.uid))
        val dump = ui.toString()
        listOf("PRIVATE MOMENT", "Zedsealed", "SealedLabel", "Sealed only").forEach { assertFalse("state mentions $it", dump.contains(it)) }
        job.cancel()
    }

    /** App fixes 25 Nov, item 4 (FD-1 c): a hidden person's remembered day leaves the Rio tab's upcoming list, not their sheet. */
    @Test fun viewModel_hiddenPeoplesDaysLeaveTheRioTabUpcoming_butStayInMoments() {
        val s = seed()
        val soon = java.time.LocalDate.now().plusDays(10)
        runBlocking {
            val c = app.container
            c.people.addMoment(com.riyo.app.domain.people.LifeMoment(personId = s.hid.id, kind = com.riyo.app.domain.people.MomentKind.BIRTHDAY, month = soon.monthValue, day = soon.dayOfMonth))
            c.people.addMoment(com.riyo.app.domain.people.LifeMoment(personId = s.amma.id, kind = com.riyo.app.domain.people.MomentKind.BIRTHDAY, month = soon.monthValue, day = soon.dayOfMonth))
        }
        val vm = PeopleViewModel(app.container)
        val job = CoroutineScope(Dispatchers.Default).launch { vm.ui.collect { } }
        compose.waitUntil(20_000) { vm.ui.value.loaded && vm.ui.value.moments.size == 2 && vm.ui.value.upcoming.isNotEmpty() }
        val ui = vm.ui.value
        assertTrue("the hidden person's day is still theirs", ui.moments.any { it.personId == s.hid.id })
        assertFalse("the hidden person's day is not on the Rio tab", ui.upcoming.any { it.moment.personId == s.hid.id || it.title.contains("Quietone") })
        assertTrue("a visible person's day is", ui.upcoming.any { it.moment.personId == s.amma.id && it.title == "Amma" })
        job.cancel()
    }

    @Test fun personDetail_showsNoMomentTitleOrText_andTheDeleteToggleStillWorks() {
        val s = seed()
        compose.setContent { RiyoTheme(dark = false) { PeopleScreen(Nav(rememberNavController()), asTab = false, openPerson = s.amma.id) } }
        compose.waitUntil(20_000) { allText().any { it == "YOUR RELATIONSHIP" } }
        compose.mainClock.advanceTimeBy(1_000)
        val shown = allText()
        assertTrue("Person Detail is on screen", shown.contains("INTENTIONS"))
        assertTrue("the survivor keeps the shared record", shown.contains("A trip together"))
        assertFalse("no Moment section", shown.any { it.contains("MOMENTS WITH THEM") })
        listOf("PRIVATE MOMENT TITLE", "PRIVATE MOMENT TEXT").forEach { t -> assertFalse("Person Detail shows '$t'", shown.any { it.contains(t) }) }
        assertFalse("a sealed participant is never named", shown.any { it.contains("Zedsealed") || it.contains("SealedLabel") })
        compose.onAllNodes(hasText("Remove Amma from People") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { allText().any { it == "Also delete the Moments only they were part of" } }
        val toggle = compose.onAllNodes(isToggleable()).onLast()
        toggle.assertIsOff()
        toggle.performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(500)
        compose.onAllNodes(isToggleable()).onLast().assertIsOn()
        listOf("PRIVATE MOMENT TITLE", "PRIVATE MOMENT TEXT").forEach { t -> assertFalse("the dialog shows '$t'", allText().any { it.contains(t) }) }
    }
}
