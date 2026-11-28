package com.riyo.app.ui.mio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.MainActivity
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringSuggestions
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.Suggestions
import com.riyo.app.ui.mio.recurring.AutopayContent
import com.riyo.app.ui.mio.recurring.EditForm
import com.riyo.app.ui.mio.recurring.MioVisit
import com.riyo.app.ui.mio.recurring.RecurringViewModel
import com.riyo.app.ui.mio.recurring.SubscriptionDetailContent
import com.riyo.app.ui.mio.recurring.SubscriptionsContent
import com.riyo.app.ui.mio.recurring.SuggestionRead
import com.riyo.app.ui.mio.recurring.WriteOutcome
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Mio MB-2 T-06 (plan R5 section 3; spec S-17, G-1, G-2, A-2): the hidden-amounts privacy tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RouteBHiddenAmountsPrivacyTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val names = listOf("Streamflix", "Primeshop", "Insurer", "Musicbox")
    private fun leaks(): List<String> = MioUiTestKit.allText(compose).filter { t -> names.any { t.contains(it) } || t.contains("499") || t.contains("199") || t.contains("₹") }
    private val today = java.time.LocalDate.of(2026, 11, 1)
    private val a = k.monthly23("a", "Streamflix")
    private val b = AutopayEvidence.setByOwner(k.monthly23("b", "Primeshop", 19_900L), AutopayStatus.ACTIVE, k.d(2026, 10, 24))
    private val sug get() = RecurringSuggestions.compute(k.series("Musicbox", k.d(2026, 8, 23), k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)

    @Test fun a_theSubscriptionsSectionHidesEveryNameAndAmount_andSpeaksAmountHidden() {
        val s = ShowAmounts.DEFAULT
        compose.setContent { RiyoTheme(dark = false) { SubscriptionsContent(RecurringViews.register(listOf(a, b), 0, today, emptyList(), s), RecurringViews.suggestionRows(sug, s), s, {}, {}, {}, {}, {}, {}, {}) } }
        assertEquals(emptyList<String>(), leaks())
        assertTrue(MioUiTestKit.has(compose, RouteBWords.t("W-38")))
        assertFalse("a masked value is never read as bullets alone", MioUiTestKit.allText(compose).contains("•••• ••••"))
    }

    @Test fun a_theDetailHidesEveryNameAndAmount() {
        val d = RecurringViews.detail(a, 1, 2, k.d(2026, 11, 30), null, k.CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT)
        compose.setContent { RiyoTheme(dark = false) { SubscriptionDetailContent(d, ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}) } }
        assertEquals(emptyList<String>(), leaks())
    }

    @Test fun a_theAutopaySectionHidesEveryNameAndAmount() {
        val s = ShowAmounts.DEFAULT
        val withAlert = Suggestions(emptyList(), emptyList(), RecurringSuggestions.compute(emptyList(), listOf(com.riyo.app.domain.mio.recurring.AutopayNotice("insurer", "Insurer", k.d(2026, 10, 30))), emptyList(), { false }, k.CFG, k.zone).autopay)
        compose.setContent { RiyoTheme(dark = false) { AutopayContent(RecurringViews.autopay(listOf(a, b), 0, today, emptyList(), s), RecurringViews.autopaySuggestionRows(withAlert, s), s, {}, {}, {}, {}, {}, {}, {}) } }
        assertEquals(emptyList<String>(), leaks())
    }

    @Test fun b_everyResetEvent_hidesAgain_andClearsTheVisitsNotNowSet() {
        // Leaving (the route effect, F-01, calls this), and a new process (a new holder).
        val v = MioVisit(); v.toggleShow(); v.putAside("streamflix")
        v.leave()
        assertEquals(ShowAmounts.DEFAULT, v.show.value); assertTrue(v.notNow.value.isEmpty())
        assertEquals(ShowAmounts.DEFAULT, MioVisit().show.value)
        // MainActivity.onStop: background and screen lock both stop the activity.
        runBlocking { app.container.settings.setOnboardingDone(true) }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        app.container.mioVisit.toggleShow(); app.container.mioVisit.putAside("streamflix")
        assertTrue(app.container.mioVisit.show.value.visible)
        scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals(ShowAmounts.DEFAULT, app.container.mioVisit.show.value); assertTrue(app.container.mioVisit.notNow.value.isEmpty())
        scenario.close()
    }

    @Test fun c_oneNumbering_aRecordHasTheSameHiddenNumberOnItsListAndItsDetail() {
        val vm = RecurringViewModel(app.container) { emptyList() }
        val list = listOf(a, b, k.monthly23("c", "Musicbox"))
        val reg = RecurringViews.register(list, 0, java.time.LocalDate.now(), emptyList(), ShowAmounts.DEFAULT)
        reg.rows.forEach { row ->
            val r = list.single { it.id == row.recordId }
            assertEquals(row.name, vm.detail(r, list, fromAutopay = false, SuggestionRead.Loading, ShowAmounts.DEFAULT).name)
        }
        val ap = RecurringViews.autopay(list, 0, java.time.LocalDate.now(), emptyList(), ShowAmounts.DEFAULT)
        ap.rows.forEach { row -> assertEquals(row.name, vm.detail(list.single { it.id == row.recordId }, list, fromAutopay = true, SuggestionRead.Loading, ShowAmounts.DEFAULT).name) }
        // Negative control: today's numbering by position in all records (RecurringViewModel.kt:74-75 before MB-2) differs for b.
        assertTrue(list.indexOfFirst { it.id == "b" } + 1 != ap.rows.indexOfFirst { it.recordId == "b" } + 1 || ap.rows.size != list.size)
    }

    @Test fun e_oneShowAmountsPerVisit_sharedByEveryMioPage() {
        val vm1 = RecurringViewModel(app.container) { emptyList() }
        val vm2 = RecurringViewModel(app.container) { emptyList() }
        vm1.toggleShow()
        assertTrue(vm2.show.value.visible)
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.resolve("com/riyo/app/ui/mio")
        val banned = listOf("rememberSaveable", "SavedStateHandle", "DataStore", "SharedPreferences", "Parcelize", "Bundle", "@Entity", "onSaveInstanceState")
        src.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f -> banned.forEach { w -> assertFalse("${f.name}: $w", f.readText().contains(w)) } }
    }

    /** (f) R2 (M-4): Edit opened with Show amounts off holds no stored name or amount digit; How often can still be saved. */
    @Test fun f_theMaskedEditForm_andSavingOnlyHowOftenKeepsTheStoredNameAndAmount() {
        val c = app.container
        val made = runBlocking { c.mioRecurring.createByHand("Streamflix", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, java.time.LocalDate.now()) } as RecurringWrite.Ok
        val vm = RecurringViewModel(c) { emptyList() }
        val start = vm.editStart(made.value, ShowAmounts.DEFAULT)
        assertEquals(null, start)
        compose.setContent { RiyoTheme(dark = false) { EditForm(start, hiddenName = "Subscription 1 of 1", interval = RecurringInterval.MONTHLY, allowUnknown = false, onSave = { _, _, _ -> }, onCancel = {}) } }
        assertEquals(emptyList<String>(), leaks())
        assertEquals(2, MioUiTestKit.allText(compose).count { it == ShowAmounts.MASK })
        assertTrue(MioUiTestKit.has(compose, "To change the name or amount, go back and turn on Show amounts."))
        assertTrue(MioUiTestKit.has(compose, "Subscription 1 of 1")); assertTrue(MioUiTestKit.has(compose, RouteBWords.t("W-38")))
        var out: WriteOutcome? = null
        vm.edit(made.value, null, null, RecurringInterval.QUARTERLY) { out = it }
        MioUiTestKit.idleUntil { out != null }
        val after = runBlocking { c.mioRecurring.record(made.value.id) }!!
        assertEquals("Streamflix", after.displayName); assertEquals(49_900L, after.typicalAmountMinor); assertEquals(RecurringInterval.QUARTERLY, after.interval)
        // Negative control: a form pre-filled from the stored name would leak it.
        assertTrue(vm.editStart(made.value, ShowAmounts.DEFAULT.reveal())!!.first == "Streamflix")
    }
}
