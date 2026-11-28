package com.riyo.app.ui

import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AppContainer
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.ReadFailingTestApplication
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.recordingUncaught
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * T2 (STORAGE_ERROR_HANDLING_CHECK_2026-11-25 section 4.4; owner's answer S1, 26 Nov 2026): every screen data flow and one-shot
 * screen read, with Riyo's storage opened and its reads then failing (database queries and the settings file). Each must become
 * the one explicit storage-read state: no crash ("Riyo keeps stopping"), and no empty, zero or calm stand-in in its place.
 * Each case gets a fresh application and container (Robolectric).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = ReadFailingTestApplication::class)
class ScreenFlowsStorageFailureTest(private val case: Case) {
    /** [where]: the name the state must record (or another read of the same ViewModel, which may fail first). [noStandIn]: the value must still be no stand-in. */
    class Case(val where: String, val noStandIn: ((Any?) -> Boolean)? = null, val open: (AppContainer) -> Flow<*>) {
        override fun toString() = where
    }

    companion object {
        private fun c(where: String, noStandIn: ((Any?) -> Boolean)? = null, open: (AppContainer) -> Flow<*>) = Case(where, noStandIn, open)
        private fun h(vararg kv: Pair<String, Any?>) = SavedStateHandle(mapOf(*kv))

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = listOf(
            // ---- Home (the start screen) and the app shell
            c("lifeMinutesFlow (HomeViewModel.life)") { HomeViewModel(it).life },
            c("forecastFlow (HomeViewModel.forecast)") { HomeViewModel(it).forecast },
            c("HomeViewModel.activeExperiment") { HomeViewModel(it).activeExperiment },
            c("HomeViewModel.state", { (it as HomeState).loaded == false }) { HomeViewModel(it).state },
            c("HomeViewModel.ui") { HomeViewModel(it).ui },
            c("HomeViewModel.lifeMoment") { HomeViewModel(it).lifeMoment },
            c("HomeViewModel.glimpses") { HomeViewModel(it).glimpses },
            c("HomeViewModel.inRiyo") { HomeViewModel(it).inRiyo },
            c("HomeViewModel.priorityOffer") { HomeViewModel(it).priorityOffer },
            c("HomeViewModel.holdBack") { HomeViewModel(it).holdBack },
            c("HomeViewModel.suggestionCount") { HomeViewModel(it).suggestionCount },
            c("HomeViewModel.signal") { HomeViewModel(it).signal },
            c("HomeViewModel.packages") { HomeViewModel(it).packages },
            c("SettingsViewModel.settings", { it == null }) { SettingsViewModel(it).settings },
            c("SettingsViewModel.storedCount") { SettingsViewModel(it).storedCount },
            c("SettingsViewModel.hiddenPeople") { SettingsViewModel(it).hiddenPeople },
            c("SettingsViewModel.removal") { SettingsViewModel(it).removal },
            c("SettingsViewModel.peopleCounts") { SettingsViewModel(it).peopleCounts },
            c("SettingsViewModel.loadApps") { SettingsViewModel(it).notifyingApps },
            c("SettingsViewModel.loadPriority", { it == null }) { SettingsViewModel(it).also { vm -> vm.loadPriority() }.priorityCandidates },
            // ---- other ViewModels.kt screens
            c("SpioViewModel.state") { SpioViewModel(it).state },
            c("HistoryViewModel.state") { HistoryViewModel(it).state },
            c("DiagnosticsViewModel.failedSaveAttempts") { DiagnosticsViewModel(it).failedSaveAttempts },
            c("DiagnosticsViewModel.lio") { DiagnosticsViewModel(it).lio },
            c("DiagnosticsViewModel.evidence") { DiagnosticsViewModel(it).evidence },
            c("DiagnosticsViewModel.people") { DiagnosticsViewModel(it).people },
            c("DiagnosticsViewModel.change") { DiagnosticsViewModel(it).change },
            c("DiagnosticsViewModel.behaviour") { DiagnosticsViewModel(it).behaviour },
            c("DiagnosticsViewModel.report") { DiagnosticsViewModel(it).report },
            c("ModesViewModel.state") { ModesViewModel(it).state },
            c("ProfileViewModel.state") { ProfileViewModel(it).state },
            c("SpaceDetailViewModel.title") { SpaceDetailViewModel(it, h("key" to "ALL")).title },
            c("SpaceDetailViewModel.customSpace") { SpaceDetailViewModel(it, h("key" to "ALL")).customSpace },
            c("SpaceDetailViewModel.customPosition") { SpaceDetailViewModel(it, h("key" to "ALL")).customPosition },
            c("SpaceDetailViewModel.lens") { SpaceDetailViewModel(it, h("key" to "ALL")).lens },
            c("SpaceDetailViewModel.overview") { SpaceDetailViewModel(it, h("key" to "ALL")).overview },
            c("SpaceDetailViewModel.items") { SpaceDetailViewModel(it, h("key" to "ALL")).items },
            c("SpaceDetailViewModel.filteredThreads") { SpaceDetailViewModel(it, h("key" to "ALL")).filteredThreads },
            c("SpaceDetailViewModel.categoryMuted") { SpaceDetailViewModel(it, h("key" to "ALL")).categoryMuted },
            c("SpaceDetailViewModel.catalog") { SpaceDetailViewModel(it, h("key" to "ALL")).catalog },
            c("NotificationDetailViewModel.learningEvidence") { NotificationDetailViewModel(it, h("id" to 1L)).learningEvidence },
            c("NotificationDetailViewModel.notification") { NotificationDetailViewModel(it, h("id" to 1L)).notification },
            c("NotificationDetailViewModel.rules") { NotificationDetailViewModel(it, h("id" to 1L)).rules },
            c("NotificationDetailViewModel.thread") { NotificationDetailViewModel(it, h("id" to 1L)).thread },
            c("NotificationDetailViewModel.trace") { NotificationDetailViewModel(it, h("id" to 1L)).trace },
            c("NotificationDetailViewModel.reminder") { NotificationDetailViewModel(it, h("id" to 1L)).reminder },
            c("NotificationDetailViewModel.prioritySuggestion") { NotificationDetailViewModel(it, h("id" to 1L)).prioritySuggestion },
            c("NotificationDetailViewModel.catalog") { NotificationDetailViewModel(it, h("id" to 1L)).catalog },
            c("NotificationDetailViewModel.spaceRule") { NotificationDetailViewModel(it, h("id" to 1L)).spaceRule },
            c("NotificationDetailViewModel.spaceSuggestion") { NotificationDetailViewModel(it, h("id" to 1L)).spaceSuggestion },
            c("LearningViewModel.catalog") { LearningViewModel(it).catalog },
            c("LearningViewModel.learned") { LearningViewModel(it).learned },
            c("LearningViewModel.rules") { LearningViewModel(it).rules },
            c("LearningViewModel.ruleLines") { LearningViewModel(it).ruleLines },
            c("LearningViewModel.movePatterns") { LearningViewModel(it).movePatterns },
            c("LearningViewModel.suggestions") { LearningViewModel(it).suggestions },
            c("LearningViewModel.prioritySuggestions") { LearningViewModel(it).prioritySuggestions },
            c("LearningViewModel.ruleChanges") { LearningViewModel(it).ruleChanges },
            c("AppRulesViewModel.catalog") { AppRulesViewModel(it).catalog },
            c("AppRulesViewModel.apps") { AppRulesViewModel(it).apps },
            c("SignalViewModel.state") { SignalViewModel(it).state },
            c("LearnedViewModel.state") { LearnedViewModel(it).state },
            c("CentreViewModel.gaps") { CentreViewModel(it).gaps },
            c("CentreViewModel.state") { CentreViewModel(it).state },
            // ---- the other ui/ files
            c("SrioViewModel.state") { SrioViewModel(it).state },
            c("SrioViewModel.flowGuard") { SrioViewModel(it).flowGuard },
            c("lifeMinutesFlow (SrioViewModel.life)") { SrioViewModel(it).life },
            c("forecastFlow (SrioViewModel.forecast)") { SrioViewModel(it).forecast },
            c("SrioViewModel.quietApps") { SrioViewModel(it).quietApps },
            c("SrioViewModel.weekAnswered") { SrioViewModel(it).weekAnswered },
            c("SrioViewModel.baselineFor") { SrioViewModel(it).let { vm -> kotlinx.coroutines.flow.flow { emit(vm.baselineFor(com.riyo.app.domain.behaviour.MetricSpec(com.riyo.app.domain.behaviour.MetricKind.entries.first()))) } } },
            c("BehaviourSettingsViewModel.settings") { BehaviourSettingsViewModel(it).settings },
            c("ThreadViewModel.state") { ThreadViewModel(it, h("tid" to "t")).state },
            c("ContactsOnlyViewModel.card") { ContactsOnlyViewModel(it).card },
            c("ContactsOnlyViewModel.picker") { ContactsOnlyViewModel(it).picker },
            c("LioViewModel.ui", { (it as LioUi).loaded == false }) { LioViewModel(it).ui },
            c("LioViewModel.momentPeople") { LioViewModel(it).momentPeople },
            c("MirrorViewModel.switchedOff") { MirrorViewModel(it).switchedOff },
            c("MirrorViewModel.load", { (it as MirrorViewModel.Ui).loading }) { MirrorViewModel(it).also { vm -> vm.load() }.ui },
            c("PeopleViewModel.ui") { PeopleViewModel(it).ui },
            c("PeopleViewModel.salt") { PeopleViewModel(it).let { kotlinx.coroutines.flow.flowOf(Unit) } },
            c("WorthItViewModel.rows") { WorthItViewModel(it).rows },
            c("LedgerViewModel.life") { LedgerViewModel(it).life },
            c("YourProfileViewModel.gate", { it == ProfileGate.Loading }) { YourProfileViewModel(it).gate },
            c("YourProfileViewModel.reminders") { YourProfileViewModel(it).reminders },
            c("TrioViewModel.refresh") { TrioViewModel(it).ui },
            // ---- Dio, Centre, Mio
            c("DioWorldViewModel.world") { com.riyo.app.ui.dio.DioWorldViewModel(it).world },
            c("DioArchiveViewModel.state") { com.riyo.app.ui.dio.archive.DioArchiveViewModel(it).state },
            c("DioAreaViewModel.page") { com.riyo.app.ui.dio.area.DioAreaViewModel(it, "work").page },
            c("DioAreaKeptViewModel.kept") { com.riyo.app.ui.dio.area.DioAreaKeptViewModel(it, "work", SpioPeriod.TODAY).kept },
            c("DioAreaItemViewModel.item") { com.riyo.app.ui.dio.area.DioAreaItemViewModel(it, "work", "k").item },
            c("DioBusyViewModel.state") { com.riyo.app.ui.dio.busy.DioBusyViewModel(it).state },
            c("RiyoCentreViewModel.state") { com.riyo.app.ui.dio.centre.RiyoCentreViewModel(it).state },
            c("RiyoCentreViewModel.results (derived from state)") { com.riyo.app.ui.dio.centre.RiyoCentreViewModel(it).results },
            c("DioChangesViewModel.state") { com.riyo.app.ui.dio.changes.DioChangesViewModel(it).state },
            c("DialSituationViewModel.ui") { com.riyo.app.ui.dio.dial.detail.DialSituationViewModel(it, "s").ui },
            c("dioWorldUiFlow (DialHomeViewModel.ui, the Dio tab)") { com.riyo.app.ui.dio.dial.home.DialHomeViewModel(it).ui },
            c("dioWorldUiFlow (DialHomeViewModel.dial, derived)") { com.riyo.app.ui.dio.dial.home.DialHomeViewModel(it).dial },
            c("dioWorldUiFlow (DioWorldHomeViewModel.ui)") { com.riyo.app.ui.dio.freeze.screens.world.DioWorldHomeViewModel(it).ui },
            c("dioWorldUiFlow (DioAwayViewModel.ui)") { com.riyo.app.ui.dio.freeze.screens.world.DioAwayViewModel(it, null).ui },
            c("dioWorldUiFlow (DioAreaWorldViewModel.ui)") { com.riyo.app.ui.dio.freeze.screens.world.DioAreaWorldViewModel(it).ui },
            c("DioExploreViewModel.state") { com.riyo.app.ui.dio.explore.DioExploreViewModel(it).state },
            c("DioAppsViewModel.state") { com.riyo.app.ui.dio.freeze.screens.apps.DioAppsViewModel(it).state },
            c("DioAppDetailViewModel.state") { com.riyo.app.ui.dio.freeze.screens.apps.DioAppDetailViewModel(it, "com.example.app").state },
            c("SituationDetailViewModel.state") { com.riyo.app.ui.dio.freeze.screens.detail.SituationDetailViewModel(it, "s").state },
            c("dioRecordWorldFlow (DioRecordChangesViewModel.world)") { com.riyo.app.ui.dio.freeze.screens.record.DioRecordChangesViewModel(it).world },
            c("dioRecordWorldFlow (DioRecordArchiveViewModel.world)") { com.riyo.app.ui.dio.freeze.screens.record.DioRecordArchiveViewModel(it).world },
            c("dioRecordWorldFlow (DioRecordSearchViewModel.world)") { com.riyo.app.ui.dio.freeze.screens.record.DioRecordSearchViewModel(it).world },
            c("DioSituationsViewModel.state") { com.riyo.app.ui.dio.situations.DioSituationsViewModel(it).state },
            c("DioSituationDetailViewModel.state") { com.riyo.app.ui.dio.situations.DioSituationDetailViewModel(it, "k").state },
            c("DioThreadsViewModel.state") { com.riyo.app.ui.dio.threads.DioThreadsViewModel(it).state },
            // Restated at equal strength under the owner's standing build delegation (Master's pin P-19 of the MB-2 plan) (additions only): the records' failed read is no stand-in (still loading, never an empty list), and the
            // section read is recorded as the app-wide state with no Ready stand-in. MIO Home's slot reads these same records.
            // Was: c("RecurringViewModel.records") { ... .records }
            c("RecurringViewModel.records", { it == null }) { com.riyo.app.ui.mio.recurring.RecurringViewModel(it).records },
            c("RecurringViewModel.suggestions", { it !is com.riyo.app.ui.mio.recurring.SuggestionRead.Ready }) {
                com.riyo.app.ui.mio.recurring.RecurringViewModel(it).also { vm -> vm.refresh() }.suggestions
            },
        ).map { arrayOf<Any>(it) }

        /** What a case's recorded name may be: its own flow, or (for a derived flow, or a ViewModel whose init reads first) its source. */
        fun accepts(case: Case, where: String): Boolean {
            val own = case.where.substringBefore(" (")
            val vm = own.substringBefore('.')
            // A pipeline's name (the screens' shared flow, guarded inside it), else the ViewModel's own flows.
            return where == own || where.startsWith("$vm.") ||
                (case.where.startsWith("RiyoCentreViewModel.results") && where == "RiyoCentreViewModel.state")
        }
    }

    @get:Rule val idle = AwaitTestDbIdle()

    @Test fun aFailedRead_isTheExplicitState_neverACrash_neverAStandIn() {
        val app = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
        val c = app.container
        // Item detail MARKS the item opened when it opens (a write, out of scope: check section 4.6 A2, reported). Its cases open the
        // screen while storage still reads, then make the reads fail: the screen was open when storage went bad.
        val openFirst = case.where.startsWith("NotificationDetailViewModel.")
        if (!openFirst) { app.failDbReads.set(true); app.failSettingsReads.set(true) }
        val uncaught = mutableListOf<Throwable>()
        var last: Any? = null
        recordingUncaught(uncaught) {
            val flow = case.open(c)
            if (openFirst) {
                repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
                com.riyo.app.TestDbIo.awaitIdle()
                shadowOf(Looper.getMainLooper()).idle()
                app.failDbReads.set(true); app.failSettingsReads.set(true)
            }
            val job = CoroutineScope(Dispatchers.Main.immediate).launch { runCatching { flow.collect { last = it } } }
            val end = System.currentTimeMillis() + 10_000
            while (c.reads.problem.value == null && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            repeat(3) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            job.cancel()
        }
        app.failDbReads.set(false); app.failSettingsReads.set(false)
        val p = c.reads.problem.value
        assertNotNull("${case.where}: no explicit storage-read state", p)
        assertTrue("${case.where}: recorded as ${p!!.where}", accepts(case, p.where))
        fun frames(e: Throwable) = e.stackTrace.filter { it.className.startsWith("com.riyo.app") }.take(6).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
        assertEquals("${case.where}: nothing may reach the crash handler (Riyo keeps stopping)", emptyList<String>(), uncaught.map { it.javaClass.name + ": " + it.message + " at " + frames(it) })
        assertTrue("${case.where}: capture is paused while storage can't be read (S3)", !c.storageUsable())
        case.noStandIn?.let { check -> assertTrue("${case.where}: a stand-in was shown in place of the failed read: $last", check(last)) }
    }
}
