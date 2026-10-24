package com.riyo.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.ContactsOnly
import com.riyo.app.domain.engine.ContactsOnlyCopy
import com.riyo.app.domain.engine.ContactsOnlyState
import com.riyo.app.domain.engine.TimerChoice
import com.riyo.app.ui.screens.ContactsOnlyActions
import com.riyo.app.ui.screens.ContactsOnlyCard
import com.riyo.app.ui.screens.ContactsOnlyCardModel
import com.riyo.app.ui.screens.ContactsOnlyPeopleContent
import com.riyo.app.ui.screens.PersonStatus
import com.riyo.app.ui.screens.PickerModel
import com.riyo.app.ui.screens.PickerRow
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** A19 screens, stateless: C-49, C-51, C-52, C-53, C-55, C-59. Synthetic names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class ContactsOnlyUiTest {
    @get:Rule val compose = createComposeRule()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val log = mutableListOf<String>()
    private val actions = object : ContactsOnlyActions {
        override fun switchOn(choice: TimerChoice) { log += "on:${choice.name}" }
        override fun switchOff() { log += "off" }
        override fun setStarred(on: Boolean) { log += "starred:$on" }
        override fun choosePeople() { log += "choose" }
        override fun openAccess() { log += "access" }
        override fun openDndGuide() { log += "dnd" }
        override fun dismissGuide() { log += "dismiss" }
        override fun add(key: String) { log += "add:$key" }
        override fun remove(key: String) { log += "remove:$key" }
        override fun search(q: String) { log += "search:$q" }
    }

    private fun card(state: ContactsOnlyState = ContactsOnlyState.Off, refusal: ContactsOnly.Block? = null, guide: Boolean = false, perm: Boolean = true, count: Int = 2) =
        ContactsOnlyCardModel(state, zone, includeStarred = false, allowedCount = count, choice = TimerChoice.DEFAULT, guideVisible = guide, refusal = refusal, permissionGranted = perm)

    private fun show(dark: Boolean = false, scale: Float = 1f, body: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) { RiyoTheme(dark = dark) { body() } }
    }

    private fun picker(hide: Boolean, perm: Boolean = true) = PickerModel(
        hideNames = hide, permissionGranted = perm, count = 2, query = "",
        allowed = listOf(PickerRow("k1", "Zed Person", PersonStatus.ALLOWED), PickerRow("k2", "Gone Person", PersonStatus.MISSING)),
        results = listOf(PickerRow("k3", "Quill Searchable", PersonStatus.NOT_ALLOWED, sameNameCount = 2), PickerRow("k4", "Muted Person", PersonStatus.NOT_ALLOWED, muted = true)),
    )

    private fun texts(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { r ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) +
                (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()) + n.children.flatMap(::walk)
        walk(r)
    }

    @Test fun c49_hideNamesOn_initialsOnly_everywhereOnThePicker() {
        show { ContactsOnlyPeopleContent(picker(hide = true), actions) }
        val all = texts().joinToString("|")
        listOf("Zed Person", "Gone Person", "Quill Searchable", "Muted Person", "Zed", "Quill").forEach { assertFalse("name leaked: $it", all.contains(it)) }
        assertTrue(all.contains("ZP")); assertTrue(all.contains("QS"))
        assertTrue("same-name note without names", all.contains("2 contacts have the same name; all of them will match."))
    }

    @Test fun c49_hideNamesOff_showsNames_andTheStatesAreWorded() {
        show { ContactsOnlyPeopleContent(picker(hide = false), actions) }
        val all = texts().joinToString("|")
        assertTrue(all.contains("Zed Person")); assertTrue(all.contains("Quill Searchable"))
        assertTrue(all.contains(ContactsOnlyCopy.NO_LONGER))
        assertTrue(all.contains(ContactsOnlyCopy.MUTED))
        assertTrue(all.contains("2 contacts called Quill Searchable; all of them will match."))
        assertTrue(all.contains("2 of 50"))
    }

    @Test fun c53_talkBack_hasStateAndNoNameWhenHidden() {
        show { ContactsOnlyPeopleContent(picker(hide = true), actions) }
        val desc = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { r ->
            fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
                (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()) + n.children.flatMap(::walk)
            walk(r)
        }
        assertTrue("rows have a description with a state", desc.any { it.contains("allowed") })
        assertTrue(desc.none { it.contains("Zed") || it.contains("Quill") })
    }

    @Test fun c55_noPermission_explainsAndPointsToTheAccessScreen_neverADialog() {
        show { ContactsOnlyPeopleContent(picker(hide = false, perm = false), actions) }
        assertTrue(texts().any { it == ContactsOnlyCopy.NO_PERMISSION })
        compose.onNodeWithText(ContactsOnlyCopy.OPEN_ACCESS).performClick()
        assertEquals(listOf("access"), log)
    }

    @Test fun c55_theCardShowsTheNoPermissionMessage_butStaysUsable() {
        show { ContactsOnlyCard(card(ContactsOnlyState.On(0L), perm = false), actions) }
        assertTrue(texts().any { it == ContactsOnlyCopy.NO_PERMISSION })
        assertTrue(texts().any { it == "Contacts only is on" || it.startsWith("Contacts only") })
    }

    @Test fun c39_switchOn_offersTheTimerChoices_andPreselectsUntilITurnItOff() {
        show { ContactsOnlyCard(card(), actions) }
        val all = texts()
        listOf("For 1 hour", "Until 8:00", "Until I turn it off").forEach { assertTrue(it, it in all) }
        compose.onNodeWithText("Turn on").performClick()
        assertEquals("the default choice is used", listOf("on:UNTIL_OFF"), log)
    }

    @Test fun c27_aRefusedSwitchOn_saysWhy() {
        show { ContactsOnlyCard(card(refusal = ContactsOnly.Block.RELAY_OFF), actions) }
        assertTrue(texts().any { it == ContactsOnlyCopy.refusal(ContactsOnly.Block.RELAY_OFF) })
    }

    @Test fun c15_notWorking_isSaidPlainly_andNeverCalledWorking() {
        show { ContactsOnlyCard(card(ContactsOnlyState.NotWorking(ContactsOnly.Why.NO_ACCESS)), actions) }
        assertTrue(texts().any { it.contains("can't work right now") })
        assertFalse(texts().any { it == "Contacts only is on" })
    }

    @Test fun c59_theDndGuide_isOneTap_dismissible_neverClaimsAnything() {
        show { ContactsOnlyCard(card(ContactsOnlyState.On(0L), guide = true), actions) }
        assertTrue(texts().any { it == ContactsOnlyCopy.GUIDE_BODY })
        compose.onNodeWithText(ContactsOnlyCopy.GUIDE_ACTION).performClick()
        compose.onNodeWithText(ContactsOnlyCopy.GUIDE_DISMISS).performClick()
        assertEquals(listOf("dnd", "dismiss"), log)
    }

    @Test fun c59_afterDismissal_theGuideStaysReachableFromTheCard() {
        show { ContactsOnlyCard(card(ContactsOnlyState.On(0L), guide = false), actions) }
        assertTrue(texts().none { it == ContactsOnlyCopy.GUIDE_BODY })
        compose.onNodeWithText(ContactsOnlyCopy.GUIDE_REOPEN).performClick()
        assertEquals(listOf("dnd"), log)
    }

    private fun largeFontCheck(dark: Boolean) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1.3f)) {
                RiyoTheme(dark = dark) { androidx.compose.foundation.lazy.LazyColumn { item { ContactsOnlyCard(card(ContactsOnlyState.On(0L), guide = true), actions) } } }
            }
        }
        val t = texts()
        assertTrue(t.any { it == "Contacts only" }); assertTrue(t.contains(ContactsOnlyCopy.GUIDE_BODY))
        ContactsOnlyCopy.LIMITS.forEach { assertTrue(it, it in t) }
        val d = compose.density.density
        val clickable = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
        assertTrue(clickable.isNotEmpty())
        clickable.forEach { n -> assertTrue("tap target ${n.size.height / d}dp for ${n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }}", n.size.height / d >= 47.5f) }
    }

    @Test fun c52_largeFont_light_everyStringRenders_andTargetsAre48dp() = largeFontCheck(dark = false)
    @Test fun c52_largeFont_dark_everyStringRenders_andTargetsAre48dp() = largeFontCheck(dark = true)

    @Test fun c51_nothingOnTheScreensShowsAMessageText() {
        // The screens are given no notification content at all; the only strings are Riyo's copy and the chosen names.
        show { ContactsOnlyCard(card(ContactsOnlyState.On(0L), guide = true), actions) }
        assertTrue(texts().none { it.contains("SENTINEL_TITLE") || it.contains("SENTINEL_BODY") })
        assertEquals(emptyList<String>(), texts().flatMap { ContactsOnlyCopy.violations(it) })
    }
}
