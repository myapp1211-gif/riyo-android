package com.riyo.app.ui.mio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.ui.mio.recurring.MioHomeContent
import com.riyo.app.ui.mio.recurring.MioHomeRoute
import com.riyo.app.ui.mio.recurring.RecurringViewModel
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Mio MB-2 T-01 (plan R5 section 3; spec S-01, S-01a, S-01b, S-01c): MIO Home, the A22-only front screen of the Mio tab. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class MioHomeUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private fun text() = MioUiTestKit.allText(compose)
    private fun has(t: String) = MioUiTestKit.has(compose, t)

    @Test fun mioHome_twoTilesNoDigitNoNameNoAmount_andTheNotShownItemsAreAbsent() {
        compose.setContent { RiyoTheme(dark = false) { MioHomeContent(ShowAmounts.DEFAULT, {}, slotLoading = false, {}, {}) } }
        assertTrue(has("MIO Home"))
        val tiles = compose.onAllNodes(hasClickAction() and (hasText(RecurringStrings.SECTION_SUBSCRIPTIONS) or hasText(RecurringStrings.SECTION_AUTOPAY))).fetchSemanticsNodes()
        assertEquals(2, tiles.size)
        assertTrue("no digit in any text or content description", text().none { s -> s.any(Char::isDigit) })
        listOf("Spending", "Received", "Life Lenses", "Open MIO Centre", "More", "Not available yet.", "RIYO", "Your money, in your life", "MIO (Money)")
            .forEach { assertFalse(it, text().any { s -> s == it || s.contains(it) && it.length > 4 }) }
        assertTrue(has(RecurringStrings.SLOT_INERT))
    }

    @Test fun s01a_theSlotSaysW64BeforeTheFirstEmission_andW81After() {
        compose.setContent { RiyoTheme(dark = false) { MioHomeContent(ShowAmounts.DEFAULT, {}, slotLoading = true, {}, {}) } }
        assertTrue(has(RouteBWords.t("W-64"))); assertFalse(has(RecurringStrings.SLOT_INERT))
    }

    @Test fun openingMioHome_readsNoDioRow_writesNothing_andShowsW81AfterTheRecordsEmit() {
        val c = app.container
        val today = LocalDate.now()
        val made = runBlocking { c.mioRecurring.createByHand("Gym Club", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, today) } as RecurringWrite.Ok
        runBlocking { c.mioRecurring.addPaymentByHand(made.value.id, today.minusDays(40), 49_900L, today) }   // past its grace by now
        var rowReads = 0
        val vm = RecurringViewModel(c) { rowReads++; emptyList() }
        compose.setContent { RiyoTheme(dark = false) { MioHomeRoute({}, {}, vm) } }
        compose.waitUntil(20_000) { has(RecurringStrings.SLOT_INERT) }
        assertFalse(has(RouteBWords.t("W-64")))
        assertEquals("opening MIO Home reads no Dio row (DM-4 (a))", 0, rowReads)
        assertNull("no question is surfaced: askedForCycleDay is unchanged", runBlocking { c.mioRecurring.record(made.value.id) }!!.askedForCycleDay)
        assertFalse("no shop name with Show amounts off", has("Gym Club"))
        assertTrue("no answer button in the slot", !has(RecurringStrings.ANSWER_CANCELLED) && !has(RecurringStrings.ANSWER_STILL))
    }

    /** S-01b: a failed records read is the app-wide storage state (W-66), never an empty slot; the flow is a guarded storage read. */
    @Test fun s01b_theRecordsFlowIsAGuardedStorageRead() {
        val vmSrc = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.resolve("com/riyo/app/ui/mio/recurring/RecurringViewModel.kt").readText()
        assertTrue(vmSrc.contains("""c.mioRecurring.observeAfterRekey().storageRead(c, "RecurringViewModel.records")"""))
        val home = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.resolve("com/riyo/app/ui/mio/recurring/MioHomeScreen.kt").readText()
        val route = home.substringAfter("fun MioHomeRoute(").substringBefore("\n}")
        assertFalse("MIO Home never refreshes (no Dio read) and never surfaces a question", route.contains("refresh(") || route.contains("surfaceQuestion("))
    }
}
