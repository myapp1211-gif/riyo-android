package com.riyo.app.rio.blabels

import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.RelationshipLabels
import com.riyo.app.ui.Nav
import com.riyo.app.ui.PeopleViewModel
import com.riyo.app.ui.people.ADD_LABEL_FIELD_TAG
import com.riyo.app.ui.people.CONTEXT_NOTE_FIELD_TAG
import com.riyo.app.ui.people.NoKeyboardLearningRequest
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.people.RelationshipContextNoteField
import com.riyo.app.ui.people.RelationshipLabelsEditor
import com.riyo.app.ui.people.RioLabelWords
import com.riyo.app.ui.people.labelFieldTag
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Signed RIO Amendment B, labels part, on today's person page (owner Q-B3): the labels editor, the header, names only on the
 * pills, the sealed and hidden rules through the real PeopleViewModel (G1-Q3), and clause (7) with Q-B1 (every label field and
 * the Context note ask the keyboard not to learn; the notice sits under the label field, owner MQ-5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RioBLabelsUiTest {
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

    // ------------------------------------------------------------------ the editor on its own

    private class Calls { val added = mutableListOf<String>(); val edited = mutableListOf<Pair<Int, String>>(); val removed = mutableListOf<Pair<Int, String>>() }

    /** The editor's labels: one composition per test (setContent may be called once), changed through this state. */
    private val shown = mutableStateOf(emptyList<String>())

    private fun editor(labels: List<String>): Calls {
        val calls = Calls()
        shown.value = labels
        compose.setContent {
            RiyoTheme(dark = false) {
                Column {
                    RelationshipLabelsEditor(1L, shown.value, onAdd = { calls.added += it }, onEdit = { i, t -> calls.edited += i to t }, onRemove = { i, t -> calls.removed += i to t })
                    Text("Season")
                }
            }
        }
        compose.waitForIdle()
        return calls
    }

    private fun show(labels: List<String>) { shown.value = labels; compose.waitForIdle() }

    @Test fun t23_theAddField_showsWhileFewerThan3_withPresetsOnlyWhileBlank_neverPreselected() {
        editor(emptyList())
        compose.onNodeWithTag(ADD_LABEL_FIELD_TAG).assertExists()
        assertTrue("no label yet: today's field", allText().contains("Who they are to you"))
        assertFalse(allText().contains(RioLabelWords.ADD_ANOTHER))
        RelationshipLabels.presets.forEach { assertTrue("preset $it offered while blank", allText().contains(it)) }
        assertFalse("nothing to save while blank: no preset is pre-selected", compose.onAllNodes(hasText("Save") and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun t23_withOneOrTwoLabels_theAddFieldSaysAddAnother_andAt3ItIsGone() {
        editor(listOf("Mom"))
        assertTrue(allText().contains(RioLabelWords.ADD_ANOTHER))
        compose.onNodeWithTag(labelFieldTag(0)).assertExists()
        show(listOf("Mom", "Mentor", "Best Friend"))
        assertEquals("no add field at 3", 0, compose.onAllNodes(androidx.compose.ui.test.hasTestTag(ADD_LABEL_FIELD_TAG)).fetchSemanticsNodes().size)
        assertFalse(allText().contains(RioLabelWords.ADD_ANOTHER))
        RelationshipLabels.presets.filterNot { it in setOf("Mom", "Best Friend") }.forEach { assertFalse("no presets at 3 ($it)", allText().contains(it)) }
        assertEquals("one Remove per label", 3, compose.onAllNodes(hasText(RioLabelWords.REMOVE) and hasClickAction()).fetchSemanticsNodes().size)
    }

    @Test fun t17_removeAndPresetActions_reachTheCallbacksWithTheirLabel() {
        val calls = editor(listOf("Mom", "Mentor"))
        compose.onAllNodes(hasText(RioLabelWords.REMOVE) and hasClickAction())[1].performClick()
        assertEquals(listOf(1 to "Mentor"), calls.removed)
        compose.onNode(hasText("Partner") and hasClickAction()).performClick()      // a preset fills the add field; it is not saved yet
        assertTrue("not saved by the tap", calls.added.isEmpty())
        compose.onNode(hasText("Save") and hasClickAction()).performClick()
        assertEquals(listOf("Partner"), calls.added)
    }

    @Test fun t25_b7_theScreenSaysSo_underTheLabelField_aboveTheCapLine() {
        editor(emptyList())
        for (labels in listOf(emptyList(), listOf("Mom"), listOf("Mom", "Mentor", "Best Friend"))) {
            show(labels)
            val t = allText()
            val lastField = maxOf(t.lastIndexOf("Who they are to you"), t.lastIndexOf(RioLabelWords.ADD_ANOTHER))
            val notice = t.indexOf(RioLabelWords.KEYBOARD); val cap = t.indexOf(RioLabelWords.CAP); val season = t.indexOf("Season")
            assertTrue("$labels: notice under the label fields ($t)", lastField in 0 until notice)
            assertTrue("$labels: then the cap line", notice < cap)
            assertTrue("$labels: then Season", cap < season)
            assertEquals("once", 1, t.count { it == RioLabelWords.KEYBOARD })
        }
    }

    // ------------------------------------------------------------------ clause (7), Q-B1: the keyboard request

    @Test fun t24_theRequestAddsTheNoLearningFlag_andKeepsTheFieldsOwnOptions() {
        val info = EditorInfo().apply { imeOptions = EditorInfo.IME_ACTION_DONE }
        var asked = false
        val inner = object : PlatformTextInputMethodRequest {
            override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                asked = true; outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_FULLSCREEN
                return android.view.inputmethod.BaseInputConnection(View(app), false)
            }
        }
        NoKeyboardLearningRequest.wrap(inner).createInputConnection(info)
        assertTrue(asked)
        assertTrue("no learning", info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        assertTrue("the field's own options stay", info.imeOptions and EditorInfo.IME_FLAG_NO_FULLSCREEN != 0)
        assertEquals(EditorInfo.IME_ACTION_DONE, info.imeOptions and EditorInfo.IME_MASK_ACTION)
    }

    private fun editorInfoOf(tag: String): EditorInfo {
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
        val focused = compose.activity.window.decorView.findFocus() ?: error("no focused view after tapping $tag")
        return EditorInfo().also { assertNotEquals("a text input session is open for $tag", null, focused.onCreateInputConnection(it)) }
    }

    @Test fun t24_b7_qb1_everyLabelFieldAndTheContextNote_askTheKeyboardNotToLearn() {
        compose.setContent {
            RiyoTheme(dark = false) {
                var note by remember { mutableStateOf("") }
                Column {
                    RelationshipLabelsEditor(1L, listOf("Mom", "Mentor"), {}, { _, _ -> }, { _, _ -> })
                    RelationshipContextNoteField(note) { note = it }
                    androidx.compose.material3.OutlinedTextField("", {}, androidx.compose.ui.Modifier.testTag("plain-field"))
                }
            }
        }
        compose.waitForIdle()
        listOf(labelFieldTag(0), labelFieldTag(1), ADD_LABEL_FIELD_TAG, CONTEXT_NOTE_FIELD_TAG).forEach { tag ->
            assertTrue("$tag asks the keyboard not to learn", editorInfoOf(tag).imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        }
        // A field outside the wrapper (like the person page's Intention field) is not changed: the test can tell the difference.
        assertTrue("an unwrapped field is not changed", editorInfoOf("plain-field").imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0)
    }

    // ------------------------------------------------------------------ through the real view model and screen

    private class Seed(val amma: Person, val hid: Person, val sealed: Person)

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
            listOf("Mom", "Mentor", "Best Friend").forEach { c.relationships.addRelationshipLabel(amma.uid, it, now) }
            listOf("HiddenOne", "HiddenTwo").forEach { c.relationships.addRelationshipLabel(hid.uid, it, now) }
            listOf("SealedOne", "SealedTwo", "SealedThree").forEach { c.relationships.addRelationshipLabel(sealed.uid, it, now) }
            c.people.setHidden(hid.id, true, now)
            c.people.deletePerson(sealed.id, now)
            Seed(amma, hid, sealed)
        }
    }

    @Test fun t19_t20_g1q3_sealedLabelsLeaveTheRioTabState_hiddenLabelsStayForTheirOwnPage() {
        val s = seed()
        val vm = PeopleViewModel(app.container)
        val job = CoroutineScope(Dispatchers.Default).launch { vm.ui.collect { } }
        compose.waitUntil(20_000) { vm.ui.value.loaded && vm.ui.value.people.size == 2 && vm.ui.value.context.isNotEmpty() }
        val ui = vm.ui.value
        assertEquals("the sealed person's labels are unreadable", setOf(s.amma.uid, s.hid.uid), ui.context.keys)
        assertEquals(listOf("Mom", "Mentor", "Best Friend"), ui.context.getValue(s.amma.uid).labels)
        assertEquals("a hidden person's labels stay readable from their own page", listOf("HiddenOne", "HiddenTwo"), ui.context.getValue(s.hid.uid).labels)
        assertFalse(ui.toString().contains("Sealed"))
        job.cancel()
    }

    @Test fun t21_namesOnlyOnThePills_andNoLabelAnywhereOnTheRioTab() {
        seed()
        compose.setContent { RiyoTheme(dark = false) { PeopleScreen(Nav(rememberNavController()), asTab = false) } }
        compose.waitUntil(20_000) { allText().contains("Amma") }
        compose.mainClock.advanceTimeBy(1_000)
        val shown = allText()
        assertTrue("the pill shows the name", shown.contains("Amma"))
        listOf("Mom", "Mentor", "Best Friend", "HiddenOne", "HiddenTwo", "SealedOne", "Quietone", "Zedsealed").forEach { assertFalse("the Rio tab shows '$it'", shown.contains(it)) }
    }

    /** Restated in the Look 2 build (Look 2 plan R5 P-12; OC-27 (a)): people/{id} is the person's full page; the same header and order. */
    @Test fun t22_theSheetHeader_showsTheLabelsInTheOrderAdded_andTheNoticeSitsAboveSeason() {
        val s = seed()
        compose.setContent { RiyoTheme(dark = false) { PeopleScreen(Nav(rememberNavController()), asTab = false, openPerson = s.amma.id) } }
        compose.waitUntil(20_000) { allText().any { it == "YOUR RELATIONSHIP" } }
        compose.mainClock.advanceTimeBy(1_000)
        val t = allText()
        assertTrue("header: the labels joined by W-7, in the order added ($t)", t.contains("Mom, Mentor, Best Friend"))
        assertFalse("at 3, no add field", t.contains(RioLabelWords.ADD_ANOTHER))
        val notice = t.indexOf(RioLabelWords.KEYBOARD); val cap = t.indexOf(RioLabelWords.CAP); val season = t.indexOf("Season")
        assertTrue("under the label fields, then the cap line, then Season ($t)", t.indexOf("YOUR RELATIONSHIP") < notice && notice < cap && cap < season)
        listOf("SealedOne", "HiddenOne").forEach { assertFalse(t.contains(it)) }
    }
}
