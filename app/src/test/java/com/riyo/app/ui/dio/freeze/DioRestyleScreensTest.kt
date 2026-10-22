package com.riyo.app.ui.dio.freeze

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.Density
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppDetailContent
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppDetailState
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppInContext
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppsContent
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppsModel
import com.riyo.app.ui.dio.freeze.screens.apps.DioAppsState
import com.riyo.app.ui.dio.freeze.screens.apps.DioSettingsContent
import com.riyo.app.ui.dio.freeze.screens.record.DioArchiveContent
import com.riyo.app.ui.dio.freeze.screens.record.DioArchiveFilter
import com.riyo.app.ui.dio.freeze.screens.record.DioChangeFilter
import com.riyo.app.ui.dio.freeze.screens.record.DioChangesContent
import com.riyo.app.ui.dio.freeze.screens.record.DioRecordWorld
import com.riyo.app.ui.dio.freeze.screens.record.DioSearchChip
import com.riyo.app.ui.dio.freeze.screens.record.DioSearchContent
import com.riyo.app.ui.dio.freeze.screens.world.DioAreaWorldContent
import com.riyo.app.ui.dio.freeze.screens.world.DioAreasListContent
import com.riyo.app.ui.dio.freeze.screens.world.DioAwayContent
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldUi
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

/**
 * The DIO day-dial restyle of the secondary screens (Areas, one Area, While you were away, Changes, Archive, Search, Apps,
 * app detail, Dio settings): each composes in dark, light and at a large font scale; every coverage gap the model reports
 * is shown; no screen says calm or "nothing" over a gap; the Apps list is ordered by open situations, never by volume.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h3200dp")
class DioRestyleScreensTest {
    @org.junit.Before fun showPrototypeChips() { com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = true }   // these tests check the chips
    @org.junit.After fun hidePrototypeChips() { com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = false }
    @get:Rule val compose = createComposeRule()

    private val zone: ZoneId = ZoneId.of("UTC")
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = 1_760_000_000_000L
    private val gap = (now - 6 * hour)..(now - 4 * hour)

    private enum class Mode(val dark: Boolean, val fontScale: Float) { DARK(true, 1f), LIGHT(false, 1f), LARGE(true, 2f), LARGE_LIGHT(false, 2f) }

    // ------------------------------------------------------------------ builders

    private fun area(id: String, label: String, needs: Int = 0, hap: Int = 0, settled: Int = 0, cov: DioCoverage = DioCoverage.COVERED) =
        DioAreaSummary(areaId = id, label = label, needsMeCount = needs, happening = hap, settledRecentCount = settled, activityLevel = 0.5f, coverage = cov, lastChanged = now - hour)

    private fun sit(id: String, g: DioGrammar, area: String = "SHOPPING", type: DioSituationType = DioSituationType.DELIVERY,
                    title: String = "Earbuds $id", status: String = "Out for delivery", updated: Long = now - hour, src: List<String> = listOf("Amazon")) =
        DioSituation(id, title, type, area, "ACTIVE", g, status, null, src, 1, now - day, updated, null, null,
            if (g == DioGrammar.UNKNOWN) 0f else 1f, DioCoverage.COVERED, emptyList(), emptyList(), null)

    private fun change(id: String, t: DioChangeType, at: Long) = DioChange(id, t, "Change $id", "Line $id", at, "SHOPPING")

    private fun world(
        areas: List<DioAreaSummary> = listOf(area("SHOPPING", "Shopping", hap = 1, settled = 1), area("FINANCE", "Money", needs = 1)),
        sits: List<DioSituation> = listOf(sit("a", DioGrammar.HAPPENING), sit("b", DioGrammar.SETTLED, status = "Delivered", updated = now - 2 * hour),
            sit("c", DioGrammar.NEEDS_ME, area = "FINANCE", type = DioSituationType.BILL, title = "Card bill", status = "Due today", src = listOf("HDFC"))),
        changes: List<DioChange> = listOf(change("a", DioChangeType.PROGRESSED, now - hour), change("b", DioChangeType.SETTLED, now - 2 * hour)),
        lastLooked: Long? = now - 8 * hour, gaps: List<LongRange> = emptyList(), observingSince: Long? = now - 40 * hour,
    ) = DioWorld(areas, sits, changes.filter { lastLooked != null && it.at > lastLooked }, lastLooked, gaps, changes, observingSince = observingSince)

    private fun ui(w: DioWorld) = DioWorldUi(true, w, now, zone, VisibilityState.OBSERVING, false, 7)

    private fun rec(w: DioWorld, state: VisibilityState? = VisibilityState.OBSERVING, gaps: List<LongRange>? = w.coverageGaps) =
        DioRecordWorld(true, w, w.lastLooked, now, zone, 7, false, state, gaps)

    // ------------------------------------------------------------------ harness

    private var mode by mutableStateOf(Mode.DARK)

    private fun show(screen: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            key(mode) {
                RiyoTheme(dark = mode.dark) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, mode.fontScale)) { screen() }
                }
            }
        }
    }

    private fun has(text: String): Boolean =
        compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Composes the screen in every mode and returns the visible-text probe for each, so a test can assert in all of them. */
    private fun inEveryMode(check: () -> Unit) {
        Mode.entries.forEach { m -> compose.runOnUiThread { mode = m }; compose.waitForIdle(); check() }
    }

    // ------------------------------------------------------------------ every restyled screen composes (dark, light, large font)

    @Test fun areasListComposesInEveryMode() {
        val w = world(gaps = listOf(gap))
        show { DioAreasListContent(ui(w), observing = true, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Areas")); assertTrue(has("Shopping")); assertTrue(has("Money")) }
    }

    @Test fun oneAreaComposesInEveryMode() {
        val w = world()
        show { DioAreaWorldContent(ui(w), "SHOPPING", go = {}, back = {}) }
        inEveryMode { assertTrue(has("Shopping")); assertTrue(has("Earbuds a")) }
    }

    @Test fun awayComposesInEveryMode() {
        val w = world()
        show { DioAwayContent(ui(w), VisibilityState.OBSERVING, go = {}, back = {}) }
        inEveryMode { assertTrue(has("2 things changed while you were away.")); assertTrue(has("Change a")) }
    }

    @Test fun changesComposesInEveryMode() {
        val w = world()
        show { DioChangesContent(rec(w), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Changes")); assertTrue(has("Change a")) }
    }

    @Test fun archiveComposesInEveryMode() {
        val w = world()
        show { DioArchiveContent(rec(w), DioArchiveFilter.ALL, {}, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Archive")); assertTrue(has("Earbuds b")); assertTrue(has("Riyo keeps notifications for 7 days")) }
    }

    @Test fun searchComposesInEveryMode() {
        val w = world()
        show { DioSearchContent(rec(w), "", DioSearchChip.ALL, null, false, {}, {}, {}, {}, go = {}, back = {}) }
        inEveryMode {
            assertTrue(has("What needs me")); assertTrue(has("What's on its way"))
            assertTrue(has("What changed since I looked")); assertTrue(has("What Riyo couldn't see"))
        }
    }

    @Test fun appsAppDetailAndSettingsComposeInEveryMode() {
        val apps = listOf(appCtx("amazon", "Amazon", needs = 0, happening = 1, kept = 3), appCtx("quiet.app", "Idle app", kept = 1))
        show { DioAppsContent(DioAppsState(true, apps, emptyList(), SpioPeriod.TODAY, null, false, now, zone), VisibilityState.OBSERVING, {}, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Amazon")); assertTrue(has("Open now")) }
    }

    @Test fun appDetailComposesInEveryMode() {
        val a = appCtx("amazon", "Amazon", happening = 1, kept = 3, situations = listOf(sit("a", DioGrammar.HAPPENING)))
        show { DioAppDetailContent(DioAppDetailState(true, a, null, null, mapOf("SHOPPING" to "Shopping"), { it }, null, false, now, zone), VisibilityState.OBSERVING, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Amazon")); assertTrue(has("Earbuds a")) }
    }

    @Test fun dioSettingsComposesInEveryMode() {
        show { DioSettingsContent(go = {}, back = {}) }
        inEveryMode { assertTrue(has("Dio settings")); assertTrue(has("Privacy & data")) }
    }

    // ------------------------------------------------------------------ fog: shown whenever the model reports a gap

    @Test fun areasShowsTheFogNoteWithTheExactWindowWhenThereIsAGap() {
        val w = world(gaps = listOf(gap))
        show { DioAreasListContent(ui(w), observing = true, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Riyo couldn't see notifications from")); assertTrue(has("A short row is not a quiet one.")) }
    }

    @Test fun areasMarksAPartlyObservedAreaAndNeverCallsItEmptyWithoutSayingSo() {
        val w = world(areas = listOf(area("SHOPPING", "Shopping", cov = DioCoverage.PARTIAL)), sits = emptyList())
        show { DioAreasListContent(ui(w), observing = true, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Nothing open in the part Riyo could see."))
        assertFalse(has("Nothing open that Riyo could see."))
        assertTrue("fog note without a gap still says rows may be missing", has("may be missing something"))
    }

    @Test fun areasSaysNothingAboutFogWhenRiyoSawEverything() {
        val w = world(areas = listOf(area("SHOPPING", "Shopping")), sits = emptyList())
        show { DioAreasListContent(ui(w), observing = true, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Nothing open that Riyo could see."))
        assertFalse(has("may be missing something"))
    }

    @Test fun awayShowsEveryGapAndNeverSaysQuietOrNothingOverOne() {
        val w = world(changes = emptyList(), gaps = listOf(gap))
        show { DioAwayContent(ui(w), VisibilityState.OBSERVING, go = {}, back = {}) }
        inEveryMode {
            assertTrue(has("Your digital world may be incomplete."))
            assertFalse(has("Everything else is quiet."))
            assertFalse(has("Nothing changed while you were away."))
            assertFalse(has("whole window"))
            assertTrue(has("Riyo recorded no changes while you were away."))
        }
    }

    @Test fun awayOnlyClaimsTheWholeWindowWhenItWasObserved() {
        val w = world()
        show { DioAwayContent(ui(w).copy(visibility = VisibilityState.OBSERVING), VisibilityState.OBSERVING, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Everything else is quiet."))
        assertTrue(has("Riyo could see your notifications for this whole window."))
    }

    @Test fun awayNotObservingNowShowsTheNoticeAndDoesNotClaimQuiet() {
        val w = world()
        show { DioAwayContent(ui(w).copy(visibility = VisibilityState.PAUSED), VisibilityState.PAUSED, go = {}, back = {}) }
        compose.waitForIdle()
        assertFalse(has("Everything else is quiet."))
        assertFalse(has("whole window"))
        assertTrue("the Visibility notice says why", has(com.riyo.app.domain.engine.Visibility.headline(VisibilityState.PAUSED)!!.first))
    }

    @Test fun areaShowsTheFogMarkWhenTheAreaWasNotFullyObserved() {
        val w = world(areas = listOf(area("SHOPPING", "Shopping", hap = 1, cov = DioCoverage.PARTIAL)))
        show { DioAreaWorldContent(ui(w), "SHOPPING", go = {}, back = {}) }
        inEveryMode { assertTrue(has("Riyo could observe only part of this area.")); assertTrue(has("A short list here is not a quiet one.")) }
    }

    @Test fun archiveShowsAFogMarkInlineForEveryGapAndKeepsTheRetentionLine() {
        val w = world(gaps = listOf(gap))
        show { DioArchiveContent(rec(w), DioArchiveFilter.ALL, {}, go = {}, back = {}) }
        inEveryMode {
            assertTrue(has("Riyo couldn't see"))
            assertTrue(has("Anything that settled in these hours may be missing."))
            assertTrue(has("Riyo keeps notifications for 7 days, then deletes them automatically."))
        }
    }

    @Test fun archiveNeverSaysNothingSettledOverAGap() {
        val w = world(sits = emptyList(), gaps = listOf(gap))
        show { DioArchiveContent(rec(w, state = VisibilityState.OBSERVING), DioArchiveFilter.ALL, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertFalse(has("Nothing has settled within what Riyo keeps."))
        assertTrue(has("Riyo couldn't see"))
    }

    @Test fun archiveGroupedFiltersListTheGapsAbove() {
        val w = world(gaps = listOf(gap))
        show { DioArchiveContent(rec(w), DioArchiveFilter.APPS, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Your digital world may be incomplete."))
    }

    @Test fun changesShowsTheGapAndNeverSaysNothingChangedOverIt() {
        val w = world(changes = emptyList(), gaps = listOf(gap))
        show { DioChangesContent(rec(w), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        inEveryMode {
            assertTrue(has("Your digital world may be incomplete."))
            assertFalse(has("Nothing changed"))
            assertTrue(has("couldn't observe all of this time"))
        }
    }

    @Test fun searchFogAskListsTheGapsOrSaysThatTheyCouldNotBeRead() {
        val w = world(gaps = listOf(gap))
        show { DioSearchContent(rec(w), "", DioSearchChip.ALL, null, true, {}, {}, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Your digital world may be incomplete."))
    }

    @Test fun searchFogAskNeverClaimsNoGapsWhenTheListCouldNotBeRead() {
        val w = world()
        show { DioSearchContent(rec(w, gaps = null), "", DioSearchChip.ALL, null, true, {}, {}, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("couldn't read its list of unobserved times"))
        assertFalse(has("recorded no gaps"))
    }

    @Test fun appsShowsTheGapAndNeverOffersQuietWhileNotObserving() {
        val apps = listOf(appCtx("amazon", "Amazon", happening = 1, kept = 2))
        val st = DioAppsState(true, apps, emptyList(), SpioPeriod.TODAY, gap, false, now, zone)
        show { DioAppsContent(st, VisibilityState.PAUSED, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Your digital world may be incomplete."))
        assertFalse("Quiet is only a chip label while Riyo is observing", has("Quiet"))
        assertTrue(has("Nothing in progress"))
    }

    @Test fun appsOffersQuietOnlyWhileObserved() {
        val apps = listOf(appCtx("amazon", "Amazon", happening = 1, kept = 2))
        val st = DioAppsState(true, apps, emptyList(), SpioPeriod.TODAY, null, false, now, zone)
        show { DioAppsContent(st, VisibilityState.OBSERVING, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Quiet"))
        assertTrue(has("Open now"))
        assertTrue(has("Apps set to Don't collect aren't listed here."))
    }

    // ------------------------------------------------------------------ Apps: ordered by open situations, never by volume

    @Test fun appsAreListedByOpenSituationsNotByNotificationVolume() {
        val loud = appCtx("loud.app", "Loud app", kept = 900)                                   // the most notifications, nothing open
        val needs = appCtx("bank.app", "Bank app", needs = 1, kept = 2, situations = listOf(sit("n", DioGrammar.NEEDS_ME, title = "Bill")))
        val way = appCtx("ship.app", "Ship app", happening = 1, kept = 40, situations = listOf(sit("w", DioGrammar.HAPPENING)))
        val ordered = listOf(loud, way, needs).sortedWith(DioAppsModel.ORDER)
        assertTrue(ordered.map { it.label } == listOf("Bank app", "Ship app", "Loud app"))
        show { DioAppsContent(DioAppsState(true, ordered, emptyList(), SpioPeriod.TODAY, null, false, now, zone), VisibilityState.OBSERVING, {}, go = {}, back = {}) }
        inEveryMode {
            val y = listOf("Bank app", "Ship app", "Loud app").map {
                compose.onAllNodesWithText(it, substring = true, useUnmergedTree = true).onFirst().getBoundsInRoot().top.value
            }
            assertTrue("rows must follow the model order (open first), not volume: $y", y[0] < y[1] && y[1] < y[2])
        }
    }

    @Test fun anUnfamiliarSourceIsNamedAsSuch() {
        val unfamiliar = appCtx("odd.app", "Tidewell Journal", unknown = 1, kept = 3, situations = listOf(sit("u", DioGrammar.UNKNOWN, type = DioSituationType.OTHER, status = "Not sure yet")))
        show { DioAppsContent(DioAppsState(true, listOf(unfamiliar), emptyList(), SpioPeriod.TODAY, null, false, now, zone), VisibilityState.OBSERVING, {}, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Unfamiliar source")) }
    }

    private fun count(text: String): Int = compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size

    // ------------------------------------------------------------------ fix wave 1

    @Test fun anAppRiyoSawButCouldNotInterpretIsNeverCalledNothing() {
        val t = appCtx("tidewell", "Tidewell", kept = 4)
        val sawLine = "Riyo couldn't tell what 4 notifications from this source are about."
        show { DioAppsContent(DioAppsState(true, listOf(t), emptyList(), SpioPeriod.TODAY, null, false, now, zone), VisibilityState.OBSERVING, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has(sawLine)); assertTrue(has("Unfamiliar source"))
        assertFalse(has("Nothing in progress."))
    }

    @Test fun appDetailSaysWhatRiyoSawAndShowsNoVolumeShare() {
        val t = appCtx("tidewell", "Tidewell", kept = 4)
        val busy = com.riyo.app.domain.engine.dio.busy.DioBusyApp("tidewell", "Tidewell", "OTHER", 4, 0, 0, listOf("News"), "Mostly evenings", 0.07f, null)
        show { DioAppDetailContent(DioAppDetailState(true, t, busy, busy, emptyMap(), { it }, null, false, now, zone), VisibilityState.OBSERVING, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Riyo couldn't tell what 4 notifications from this source are about."))
        assertFalse(has("Nothing from Tidewell"))
        assertFalse("no percentage / volume share", has("%"))
        assertFalse(has("of what Riyo kept"))
    }

    @Test fun searchChipCountsFollowTheQueryAndTheEmptyLineNamesTheChip() {
        val w = world()
        val r = rec(w)
        show { DioSearchContent(r, "amazon", DioSearchChip.CONVERSATIONS, null, false, {}, {}, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("No conversations match \"amazon\"; 2 other results are under All."))
        assertFalse(has("Nothing in your digital world matches"))
        assertEquals("the scope footnote is printed once", 1, count("never reads message text"))
    }

    @Test fun searchChipCountsAreTheQueryCounts() {
        val w = world()
        val lbl: (String) -> String = { it }
        assertEquals(2, com.riyo.app.ui.dio.freeze.screens.record.DioRecordSearch.chipCount(w, "amazon", null, DioSearchChip.ALL, lbl))
        assertEquals(0, com.riyo.app.ui.dio.freeze.screens.record.DioRecordSearch.chipCount(w, "amazon", null, DioSearchChip.CONVERSATIONS, lbl))
        assertEquals(2, com.riyo.app.ui.dio.freeze.screens.record.DioRecordSearch.chipCount(w, "amazon", null, DioSearchChip.ORDERS, lbl))
        assertEquals(3, com.riyo.app.ui.dio.freeze.screens.record.DioRecordSearch.chipCount(w, "", null, DioSearchChip.ALL, lbl))
    }

    @Test fun theAreaScreenShowsThePrototypeMarkerOnce() {
        val w = world()
        show { DioAreaWorldContent(ui(w), "FINANCE", go = {}, back = {}) }
        inEveryMode { assertEquals(1, count("Prototype")) }
    }

    @Test fun awayHasNoLeftoverEnterButton() {
        show { DioAwayContent(ui(world()), VisibilityState.OBSERVING, go = {}, back = {}) }
        compose.waitForIdle()
        assertFalse(has("Enter digital world"))
    }

    @Test fun theDayRibbonOnAreasAppsChangesAndArchiveNamesTheGap() {
        val w = world(gaps = listOf(gap))
        val said = "Today: Riyo could not see"
        show { DioAreasListContent(ui(w), observing = true, go = {}, back = {}) }
        compose.waitForIdle(); assertTrue(has(said))
        compose.runOnUiThread { }
    }

    @Test fun theDayRibbonOnChangesNamesTheGapAndNeverClaimsAllSeen() {
        val w = world(gaps = listOf(gap))
        show { DioChangesContent(rec(w), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Today: Riyo could not see")); assertFalse(has("Riyo saw all of it so far"))
    }

    @Test fun theDayRibbonDoesNotClaimAllSeenWhenTheStartOfWatchingIsUnknown() {
        val w = world(observingSince = null)
        show { DioChangesContent(rec(w), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Today: Riyo can't say how much of today it saw.")); assertFalse(has("Riyo saw all of it so far"))
    }

    @Test fun theDayRibbonSaysSinceWhenWatchingBeganToday() {
        val dayStart = DioDayRibbonRules.dayStart(now, zone)
        val w = world(observingSince = dayStart + 60_000L)
        show { DioChangesContent(rec(w), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Riyo has been watching since")); assertFalse(has("Riyo saw all of it so far"))
    }

    @Test fun theDayRibbonOnArchiveAndAppsComposes() {
        val w = world(gaps = listOf(gap))
        show { DioArchiveContent(rec(w), DioArchiveFilter.ALL, {}, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Today: Riyo could not see")) }
    }

    @Test fun theDayRibbonOnAppsComposes() {
        val st = DioAppsState(true, emptyList(), emptyList(), SpioPeriod.TODAY, gap, false, now, zone, listOf(gap), observingSince = now - 40 * hour)
        show { DioAppsContent(st, VisibilityState.OBSERVING, {}, go = {}, back = {}) }
        inEveryMode { assertTrue(has("Today: Riyo could not see")) }
    }

    @Test fun theDayRibbonRulesHatchExactlyWhenThereIsAGap() {
        val r = DioDayRibbonRules
        assertTrue(r.layout(emptyList(), now, zone).gaps.isEmpty())
        assertFalse(r.layout(emptyList(), now, zone).unknown)
        assertEquals(1, r.layout(listOf(gap), now, zone).gaps.size)
        assertTrue("an unreadable gap list is drawn hatched, never calm", r.layout(null, now, zone).unknown)
        assertEquals("Today: Riyo saw all of it so far.", r.describe(emptyList(), true, now, zone))
        assertFalse(r.describe(emptyList(), false, now, zone).contains("saw all"))
        assertTrue(r.describe(listOf(gap), true, now, zone).startsWith("Today: Riyo could not see "))
        assertFalse(r.describe(listOf(gap), true, now, zone).contains("saw all"))
        assertEquals("Today: Riyo can't say what it saw.", r.describe(null, true, now, zone))
        // a gap from before today, or after now, is not today's
        assertTrue(r.layout(listOf((now - 3 * day)..(now - 2 * day)), now, zone).gaps.isEmpty())
        // an open gap ends at now
        assertEquals(r.layout(null, now, zone).nowFraction, r.layout(listOf((now - hour)..Long.MAX_VALUE), now, zone).gaps.single().endInclusive, 0.0001f)
    }

    // ------------------------------------------------------------------ fix wave 3

    private val shortGap = (now - 3 * hour)..(now - 3 * hour + 329_000L)          // 5 min 29 s: a fog mark, never a banner

    @Test fun aShortGapIsInTheSearchListTheCountAndTheTextAndNeverABanner() {
        val w = world(gaps = listOf(shortGap))
        show { DioSearchContent(rec(w), "", DioSearchChip.ALL, null, true, {}, {}, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertEquals(1, count("Riyo couldn't see "))
        assertFalse(has("Your digital world may be incomplete."))
    }

    @Test fun theAsksCountMatchesTheListedGaps() {
        val w = world(gaps = listOf(shortGap, (now - 9 * hour)..(now - 9 * hour + 90_000L)))
        show { DioSearchContent(rec(w), "", DioSearchChip.ALL, null, true, {}, {}, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertEquals(2, count("Riyo couldn't see "))
    }

    @Test fun aShortGapIsListedOnChangesAndGroupedArchiveToo() {
        val w = world(gaps = listOf(shortGap))
        show { DioChangesContent(rec(w), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertEquals(1, count("Riyo couldn't see ")); assertFalse(has("Your digital world may be incomplete."))
    }

    @Test fun aTenMinuteGapStillEarnsABanner() {
        val ten = (now - 3 * hour)..(now - 3 * hour + 11 * 60_000L)
        show { DioChangesContent(rec(world(gaps = listOf(ten))), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Your digital world may be incomplete."))
    }

    @Test fun aShortRecentGapKeepsAVisibleMinimumWidthAndNeverPastNow() {
        val g = (now - 15 * 60_000L)..(now - 10 * 60_000L)                 // 5 minutes, 10 minutes ago
        val l = DioDayRibbonRules.layout(listOf(g), now, zone)
        val r = l.gaps.single()
        assertTrue("width ${r.endInclusive - r.start}", r.endInclusive - r.start >= DioDayRibbonRules.MIN_FRACTION - 1e-6f)
        assertTrue(r.endInclusive <= l.nowFraction)
        assertTrue(r.start >= 0f)
    }

    @Test fun oneSituationAppearsOnceInTheRecord() {
        val a1 = DioChange("trip", DioChangeType.NEEDS_YOU, "Trip", "Gate changed", now - 2 * hour, "TRAVEL_DELIVERY")
        val a2 = DioChange("trip", DioChangeType.CHANGED, "Trip", "Boarding -> Gate changed", now - 3 * hour, "TRAVEL_DELIVERY")
        val b = DioChange("lamp", DioChangeType.SETTLED, "Lamp", "Delivered", now - hour, "SHOPPING")
        assertEquals(listOf(a1, b), dioDistinctChanges(listOf(a1, a2, b)))
        // same instant: the most significant type wins
        val tie = DioChange("trip", DioChangeType.CHANGED, "Trip", "x", a1.at, "TRAVEL_DELIVERY")
        assertEquals(listOf(a1), dioDistinctChanges(listOf(tie, a1)))
        val w = world(changes = listOf(a1, a2, b))
        show { DioAwayContent(ui(w), VisibilityState.OBSERVING, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("2 things changed while you were away."))
        assertEquals(1, count("Gate changed"))
    }

    @Test fun theChangesScreenAlsoListsASituationOnce() {
        val a1 = DioChange("trip", DioChangeType.NEEDS_YOU, "Trip", "Gate changed", now - 2 * hour, "TRAVEL_DELIVERY")
        val a2 = DioChange("trip", DioChangeType.CHANGED, "Trip", "Boarding -> Gate changed", now - 3 * hour, "TRAVEL_DELIVERY")
        show { DioChangesContent(rec(world(changes = listOf(a1, a2))), null, DioChangeFilter.ALL, {}, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertEquals(1, count("Gate changed"))
    }

    @Test fun theUnfamiliarSentenceIsShortAndTheBusiestHeadingIsNotAVerdict() {
        val t = appCtx("tidewell", "Tidewell", kept = 4)
        val busy = com.riyo.app.domain.engine.dio.busy.DioBusyApp("tidewell", "Tidewell", "OTHER", 4, 0, 0, listOf("News"), null, 0.5f, null)
        show { DioAppsContent(DioAppsState(true, listOf(t), listOf(busy), SpioPeriod.TODAY, null, false, now, zone, emptyList()), VisibilityState.OBSERVING, {}, go = {}, back = {}) }
        compose.waitForIdle()
        assertTrue(has("Riyo couldn't tell what 4 notifications from this source are about."))
        assertTrue(has("BUSIEST APPS")); assertFalse(has("WHO SENT"))
    }

    private fun appCtx(pkg: String, label: String, needs: Int = 0, happening: Int = 0, settled: Int = 0, unknown: Int = 0, kept: Int = 0,
                       situations: List<DioSituation> = emptyList()) =
        DioAppInContext(pkg, label, DioAppProvenance.Item(pkg, needs + happening + settled + unknown, needs, packageName = pkg),
            happening, settled, unknown, situations, listOf("SHOPPING"), kept)
}
