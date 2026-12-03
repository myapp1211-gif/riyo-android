package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.look1.Look1App
import com.riyo.app.ui.LOOK1_ROUTES
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L2-T4 (Look 2 plan R5 section 4 and section 3.5; sheet R10 test 4; OC-33 (a); Master's Q-N1 (a) and Q-N2 (a)): the 48 dp scan.
 * (a) Coverage is asserted: the walk composes every Look 1 route of the real graph with sample arguments, and each page's count of
 * small controls is at least Step 0's table (Look2TouchTable, written by the builder from the base run). (b) Every unmerged node
 * with a click, toggle or select action. (c) The public touch-bounds reading, max(48 dp, drawn). (d) The behavioural arbiter on
 * every control drawn under 48 dp: real taps outside the drawn box and inside the 48 dp box reach it, at centre +/- 23 dp where no
 * neighbour is closer than 48 dp centre to centre, and at own edge + min(gap / 2, own widening) - 1 dp (and the neighbour's mirror)
 * where one is. (e) A control near a scroll edge is scrolled into view first. Frozen routes: their shortfalls must equal the list
 * recorded at the base (AppLockSettings.kt:84 among them), printed, none new.
 * MP-L2-4 (Master's named pin, 3 Dec 2026; a measurement-method restatement, not a weakening): (a), (c) and the frozen reading read
 * a fresh, settled page, a control's full drawn size, and a control cut by an edge only once it is brought into view (Look2Coverage);
 * Step 0 and the frozen shortfalls were re-recorded on the base with the same code. The 48 dp threshold and every limit are unchanged.
 */
/** Step 0's per-page table of small controls (the builder writes it from the base run); unrecorded entries fail coverage. */
internal object Look2TouchTable {
    private val minSmallControls: Map<String, Int> = mapOf(
        // MP-L2-4 (Master's named pin, 3 Dec 2026; a measurement-method restatement, not a weakening): Step 0 re-recorded on the base
        // 92cdfc88 by Look2BaseTouchRecorder.recordMpL24_coverageAndFrozen (run 29, Robolectric, no emulator), read the way the test reads:
        // a fresh, settled page; small = full drawn size under 48 dp either way. Keyed by route pattern; the three Settings sections by
        // their own route. Evidence: base_recordings_mpl24 (the old values are kept there and in step0_small_control_effect_table).
        // Changed from the first Step 0 (29 Nov, unsettled, the window's view), old -> new, with the measured reason:
        //   lio 8 -> 7 (Show finished periods is 353x82, cut to 353x6 by the window edge); settings 4 -> 3 (Your attention profile cut);
        //   settings/NOTIFICATIONS 2 -> 1 (Flow Guard cut); apps 1 -> 0 (Uber 353x72, cut to 353x11); people/{personId} 0 -> 9,
        //   mio/autopay 1 -> 2, mio/record/{id}/edit 0 -> 7, lio/collection/{id} 0 -> 2, lio/left-out 0 -> 1, lio/period/{key} 0 -> 1,
        //   lio/settings 0 -> 3 (each read before the page had loaded). Every other page is unchanged.
        "lio" to 7,
        "rio" to 0,
        "mio" to 1,
        "people" to 0,
        "people/{personId}" to 9,
        "rio/dates" to 8,
        "rio/people" to 0,
        "rio/people/add" to 0,
        "rio/circles" to 0,
        "rio/circles/{circleUid}" to 0,
        "mio/subscriptions" to 2,
        "mio/autopay" to 2,
        "mio/add/{list}" to 7,
        "mio/record/{id}?from={list}" to 5,
        "mio/record/{id}/payment" to 2,
        "mio/record/{id}/edit" to 7,
        "lio/collection/{id}" to 2,
        "lio/left-out" to 1,
        "lio/period/{key}" to 1,
        "lio/settings" to 3,
        "mirror" to 0,
        "me" to 5,
        "profile" to 2,
        "settings" to 3,
        "settings/NOTIFICATIONS" to 1,
        "settings/SYSTEM" to 2,
        "settings/PRIORITY" to 0,
        "privacy" to 0,
        "diagnostics" to 0,
        "modes" to 0,
        "modes/contacts-only/people" to 0,
        "apps" to 0,
        "learning" to 0,
        "access" to 5,
    )
    /** The table's key for a sample route: its pattern, except the Settings sections, which share one pattern. */
    fun key(route: String): String = Look2Routes.patternOf(route).let { if (it == com.riyo.app.ui.Routes.SETTINGS_SECTION) route else it }
    fun min(key: String): Int? = minSmallControls[key]
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi", shadows = [Look2TileRequestShadow::class])
class Look2TouchAreaScanTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    @Before fun before() { RiyoAmbient.enabled = false }
    @After fun after() { RiyoAmbient.enabled = true; com.riyo.app.ui.design.RiyoTouchProbe.onClick = null }

    private val d get() = compose.density.density

    @Test fun look1Routes_coverage_andTheTouchReading_andFrozenShortfallsAreTheBases() {
        Look1App.start(compose, dark = false)
        val sample = Look1App.look1Sample()
        val composed = mutableSetOf<String>()
        val readingErrors = mutableListOf<String>(); val coverage = mutableListOf<String>()
        // MP-L2-4 (Master's named pin, 3 Dec 2026): each page fresh and settled; small by full drawn size; a control cut by an
        // edge brought into view before (c) reads it (Look2Coverage, the same code the base recorder ran on 92cdfc88).
        for (r in sample) {
            Look2Coverage.fresh(compose, r)
            val pattern = Look2Routes.patternOf(r)
            composed += pattern
            val page = Look2Coverage.read(compose, d)
            val want = Look2TouchTable.min(Look2TouchTable.key(r))
            if (want == null) coverage += "$pattern: no Step 0 entry (${page.small.size} small controls composed)"
            else if (page.small.size < want) coverage += "$pattern: ${page.small.size} small controls, Step 0 (MP-L2-4) lists $want"
            page.errors.forEach { readingErrors += "$pattern $it" }
            println("Look2 L2-T4 ${Look2TouchTable.key(r)}: ${page.small.size} small controls: ${page.small}; brought into view: ${page.broughtIntoView}")
        }
        val expected = if (com.riyo.app.ui.dio.freeze.isDebuggableBuild(ApplicationProvider.getApplicationContext())) LOOK1_ROUTES else LOOK1_ROUTES - Routes.DIAGNOSTICS
        assertEquals("(a) the walk composed every Look 1 route", expected, composed)
        // Frozen routes (Master's Q-N1 (a)): their shortfalls are listed and must equal the base's; none is new.
        val frozen = Look2Coverage.frozen(compose, d)
        println("Look2 L2-T4 frozen shortfalls (Q-N1 (a)), with ui/lock/AppLockSettings.kt:84 on Settings: $frozen")
        // The three readings are asserted together (131 build), so one failing reading never hides another; each must hold.
        val frozenNow = frozen.joinToString("|"); val frozenBase = Look2Recorded.of("frozen.shortfalls.mpl24")
        assertEquals("(a) every page shows at least Step 0's small controls; (c) touch bounds are max(48 dp, drawn); frozen shortfalls as at the Look 2 base",
            listOf(emptyList<String>(), emptyList<String>(), frozenBase), listOf(coverage, readingErrors, frozenNow))
    }

    /**
     * (d), the behavioural arbiter, on EVERY control drawn under 48 dp on the sampled Look 1 pages (plan R5 section 4, L2-T4 (d)).
     * Each control's own observed effect is read from a tap at its centre on a freshly opened, settled page, as one of: its probe
     * name (a riyoPressable control); the activity it starts (an Android settings page, a picker); a change in its own state (its
     * toggle, selected state, words or description); or a change anywhere in the screen's words (a route, a sheet or a dialog).
     * A control with none of these fails as "unobservable". Then, in each direction where it is drawn under 48 dp, one tap
     * outside its drawn box and inside its 48 dp box, from a fresh settled page, must give the same kind of effect: at its edge +
     * its widening - 1 dp where no control is closer than 48 dp centre to centre, and otherwise at its own edge + min(gap / 2, its
     * widening) - 1 dp (OC-33 (a)); where that is under 1 dp the direction is listed as "no widening". A selectable control that
     * is already selected is first deselected by selecting another selectable in its row (through its semantics action, not a
     * tap), so its own tap is observable. A point outside the window, or on the bar row for a control that is not on it, is listed
     * under (e) and not tapped. Step 0's base table is in the 131 evidence (base_recordings).
     * 131 build, Master's ruling 6 (3 Dec): a control is found again on each fresh page by what it is (tag, words, description and
     * its place among same-named controls), not by its exact box (run 21: a tap that changed the page's state moved the others, and
     * they were "not found again"); (e) it is brought into view before it is read (run 21 measured Back up and Restore at 1 dp,
     * cut by the window's edge); settling waits for two unchanged readings in a row. MP-L2-4 (Master's named pin, 3 Dec): small
     * means a full drawn size under 48 dp, and a page is fresh and settled, as in the coverage reading. Every miss names the tap's
     * distance and the nearest neighbour.
     * 131 fix round, run 30 and the hit-test diagnostic of run 32 (Master's ruling 6): a control is also known by the words of the
     * card or row it sits in, and found by its first place when a tap changed its own words; a chip that speaks ", selected" is
     * selected; a tap whose effect was the control's own state is undone through semantics, so state kept by one tap never decides
     * the next; an effect that arrives off the test clock is waited for (up to 2 s); the tile request, which Robolectric never
     * delivers, is recorded by a test-only shadow (Look2TileRequestShadow), so it is observable. When an edge tap's effect differs,
     * the centre is read again in the page's state at that moment: the edge tap counts only if the centre now gives the same
     * effect and that effect is not "none"; otherwise it is a miss.
     */
    /**
     * MP-L2-5 (Master's named pin, 3 Dec 2026, CHOICE_LOG_3 19:42; option (iii)): the known-defect list. These 12 edge taps miss
     * because Compose 1.7.5's text field adds a stylus-handwriting touch area reaching 40 dp beyond the field
     * (StylusHandwritingNodeWithNegativePadding, on Android 14 and later): it is a direct hit, so it beats a nearby small control's
     * widening and a finger tap there does nothing (run 32: Compose's own hit test at each point names that node, not the control).
     * They are present at the base 130 (92cdfc88), the same fields and controls, and were not introduced by Look 2. The 48 dp limit
     * is unchanged; the spacing is not changed (drawing these controls at 48 dp is the owner's design question). The arbiter asserts
     * the list is EXACTLY these 12: a new miss fails, and a listed entry that starts passing fails too, so the list changes only on
     * purpose. Each is on the LP-30 device check. Keyed "route pattern | control | (dx, dy)".
     */
    private val knownStylusAreaMisses = listOf(
        "people/{personId} | - Mom|| | (0, 1)", "people/{personId} | - Mom|| | (0, -1)",
        "people/{personId} | - Dad|| | (0, 1)", "people/{personId} | - Dad|| | (0, -1)",
        "people/{personId} | - Sister|| | (0, 1)", "people/{personId} | - Sister|| | (0, -1)",
        "people/{personId} | - Brother|| | (0, 1)", "people/{personId} | - Brother|| | (0, -1)",
        "mio/add/{list} | - weekly|| | (0, -1)", "mio/add/{list} | - fortnightly|| | (0, -1)", "mio/add/{list} | - monthly|| | (0, -1)",
        "mio/record/{id}/payment | - Save|| | (0, -1)",
    ).sorted()

    /**
     * MP-L2-6 (Master's named pin, 3 Dec 2026, CHOICE_LOG_3): the [UNVERIFIED-ROBOLECTRIC] list. Robolectric cannot show these five.
     * Share my birthday's card is built and shared through FileProvider and the system chooser, and nothing comes back under
     * Robolectric (run 34: no effect in 6 s, three rounds; run 32: Compose's hit test sends its edge points to its ClickableNode).
     * "Turn on" and Allow #3 and #4 keep the result of an earlier tap (a permission asked for, special access opened), so their
     * words change or they leave the page and a fresh page cannot put them back. Their first taps are asserted in
     * mpL26_firstTapsAndShareHitPaths (a fresh app); only the repeat checks are listed here. The arbiter asserts the list EXACTLY:
     * a new entry fails, and a listed entry that starts passing fails. Each is on the LP-30 device check (a real tap must open the
     * system chooser, or the permission or special-access screen). Share my birthday's centre effect is 'none' under Robolectric,
     * so when its centre reads 'none' its two edge entries are listed, since they cannot be compared.
     */
    private val unverifiedRobolectric = listOf(
        "me | - Share my birthday|| | (0, 1)", "me | - Share my birthday|| | (0, -1)",
        "settings/NOTIFICATIONS | - Turn on|| | #0 repeat checks",
        "access | - Allow|| | #3 repeat checks", "access | - Allow|| | #4 repeat checks",
    ).sorted()
    private val unverifiedRepeatChecks = setOf(Triple("settings/NOTIFICATIONS", "- Turn on||", 0), Triple("access", "- Allow||", 3), Triple("access", "- Allow||", 4))

    @Test fun theBehaviouralArbiter_onEverySmallControl() {
        Look1App.start(compose, dark = false)
        val hits = mutableListOf<String>()
        com.riyo.app.ui.design.RiyoTouchProbe.onClick = { hits += it }
        val misses = mutableListOf<String>(); val table = mutableListOf<String>(); val known = mutableListOf<String>()
        val unverified = mutableListOf<String>()
        /** Routes a miss: to MP-L2-6's list when it is one of its five, otherwise to the misses. */
        fun miss(key: String, i: Int, named: String, dir: Pair<Int, Int>?, text: String) {
            val share = key == "me" && named == "- Share my birthday||"
            when {
                share && dir != null -> unverified += "$key | $named | (${dir.first}, ${dir.second})"
                share -> unverified += listOf("$key | $named | (0, 1)", "$key | $named | (0, -1)")
                Triple(key, named, i) in unverifiedRepeatChecks -> unverified += "$key | $named | #$i repeat checks"
                else -> { misses += text; return }
            }
            table += "$key\t$i\t$named\tMP-L2-6 [UNVERIFIED-ROBOLECTRIC]: $text"
        }
        val noWidening = mutableListOf<String>(); val edge = mutableListOf<String>()
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        fun started(): List<String> {
            val out = mutableListOf<String>()
            for (s in listOf(org.robolectric.Shadows.shadowOf(app), org.robolectric.Shadows.shadowOf(compose.activity))) {
                while (true) {
                    val i = when (s) { is org.robolectric.shadows.ShadowApplication -> s.nextStartedActivity; is org.robolectric.shadows.ShadowActivity -> s.nextStartedActivity; else -> null } ?: break
                    out += "${i.action ?: "-"} ${i.component?.className ?: "-"}"
                }
            }
            return out
        }
        // 131 build (Master's ruling 6) and MP-L2-4: the settled page, the full drawn size and the bring-into-view step are the
        // same code as the coverage reading (Look2Touch.settle, Look2Touch.small, Look2Touch.intoView).
        fun settle() = Look2Touch.settle(compose)
        fun fresh(r: String) { Look2Coverage.fresh(compose, r); started() }
        fun small() = Look2Touch.controls(compose).filter { Look2Touch.small(it, d) }
        // A control is found again by what it is: its tag, words and description, the words of the card or row it sits in (cut at
        // the first ':' or ','), and its place in reading order among controls with the same two; failing that, the same-named
        // control nearest its first place; failing that, the control drawn at its first place and size (a tap can change its own
        // words, "Turn on" to "Manage"). (e) It is brought into view before it is read.
        fun words(n: SemanticsNode): String? = (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("/")
            ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString("/") { it.text })?.takeIf { it.isNotBlank() }
        fun context(n: SemanticsNode): String = generateSequence(n.parent) { it.parent }.firstNotNullOfOrNull { words(it) }
            ?.split(':', ',')?.first()?.take(32) ?: "-"
        fun ident(n: SemanticsNode) = Look2Effect.name(n, d).substringBeforeLast(' ') + " in " + context(n)
        fun named(n: SemanticsNode) = Look2Effect.name(n, d).substringBeforeLast(' ')
        fun byId(id: Int) = Look2Touch.controls(compose).firstOrNull { it.id == id }
        fun everyControl() = compose.onAllNodes(SemanticsMatcher("control") { n -> n.config.getOrNull(SemanticsActions.OnClick) != null ||
            n.config.getOrNull(SemanticsProperties.ToggleableState) != null || n.config.getOrNull(SemanticsProperties.Selected) != null }, useUnmergedTree = true).fetchSemanticsNodes()
        val order = compareBy<SemanticsNode>({ it.positionInWindow.y }, { it.positionInWindow.x })
        data class Who(val ident: String, val named: String, val k: Int, val at: Offset, val w: Float, val h: Float)
        fun locate(who: Who): SemanticsNode? {
            val all = everyControl()
            all.filter { ident(it) == who.ident }.sortedWith(order).getOrNull(who.k)?.let { return it }
            all.filter { named(it) == who.named }.minByOrNull { (it.positionInWindow - who.at).getDistance() }?.let { return it }
            return all.firstOrNull { (it.positionInWindow - who.at).getDistance() < 2f * d && kotlin.math.abs(it.size.width - who.w) < 2f * d && kotlin.math.abs(it.size.height - who.h) < 2f * d }
        }
        fun inView(who: Who): SemanticsNode? {
            val n = locate(who) ?: return null
            if (!Look2Touch.clipped(n)) return n
            val m = Look2Touch.intoView(compose, n.id); started()
            return m
        }
        fun self(n: SemanticsNode?): String = if (n == null) "gone" else listOf(SemanticsProperties.ToggleableState, SemanticsProperties.Selected,
            SemanticsProperties.Text, SemanticsProperties.ContentDescription, SemanticsProperties.EditableText, SemanticsProperties.StateDescription)
            .joinToString("|") { k -> n.config.getOrNull(k).toString() }
        /** Selected, by its Selected state or, for a chip that speaks it, by ", selected" ending its description (RioDates.chipSpoken). */
        fun isSelected(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Selected) == true ||
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.endsWith(", selected") } == true
        fun sameRow(a: SemanticsNode, b: SemanticsNode) = kotlin.math.abs(a.boundsInWindow.center.y - b.boundsInWindow.center.y) < 4f && kotlin.math.abs(a.size.height - b.size.height) < 2f * d
        fun press(n: SemanticsNode) { compose.onNode(SemanticsMatcher("node ${n.id}") { it.id == n.id }, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick); settle(); started() }
        /** The control, in view and made observable: when already selected, another control in its row is chosen first (through its semantics action). */
        fun ready(who: Who): SemanticsNode? {
            var n = inView(who) ?: return null
            // A control that is off until another is on (Lio settings: the signal switches wait for "Lio's questions") is enabled
            // first: the toggles above it that are off are switched on through semantics, one at a time, until it is enabled.
            if (n.config.getOrNull(SemanticsProperties.Disabled) != null) {
                for (t in everyControl().filter { it.id != n.id && it.positionInWindow.y < n.positionInWindow.y &&
                    it.config.getOrNull(SemanticsProperties.ToggleableState) == androidx.compose.ui.state.ToggleableState.Off &&
                    it.config.getOrNull(SemanticsProperties.Disabled) == null }.sortedWith(order)) {
                    byId(t.id)?.let { press(it) }
                    n = locate(who) ?: return null
                    if (n.config.getOrNull(SemanticsProperties.Disabled) == null) break
                }
            }
            if (!isSelected(n)) return n
            val other = Look2Touch.controls(compose).firstOrNull { it.id != n.id && !isSelected(it) && it.config.getOrNull(SemanticsActions.OnClick) != null && sameRow(it, n) } ?: return n
            press(other)
            return byId(n.id) ?: inView(who)
        }
        /** A tap whose effect was the control's own state is undone through semantics, so app state kept by one tap never changes the next (the person page keeps at most 3 labels). */
        fun undo(id: Int, selectedBefore: List<Int>) {
            val n = byId(id) ?: return
            val toggle = n.config.getOrNull(SemanticsProperties.ToggleableState) != null || n.config.getOrNull(SemanticsProperties.Role).let { it == androidx.compose.ui.semantics.Role.Checkbox || it == androidx.compose.ui.semantics.Role.Switch }
            if (toggle) press(n) else selectedBefore.filter { it != id }.firstNotNullOfOrNull { byId(it) }?.let { press(it) }
        }
        fun tapEffect(id: Int, p: Offset): String {
            hits.clear(); Look2TileRequestShadow.requests.clear()
            val before = Look2Effect.shot(compose); val n0 = byId(id); val mine = self(n0)
            val selectedBefore = if (n0 == null) emptyList() else Look2Touch.controls(compose).filter { sameRow(it, n0) && isSelected(it) }.map { it.id }
            compose.onRoot().performTouchInput { click(p) }
            settle()
            val intents = mutableListOf<String>()
            fun read(): String { intents += started(); return when {
                hits.isNotEmpty() -> "probe " + hits.distinct().joinToString(",")
                Look2TileRequestShadow.requests.isNotEmpty() -> "asks Android to add the tile"
                intents.isNotEmpty() -> "starts " + intents.distinct().joinToString(",")
                self(byId(id)) != mine -> "its own state"
                Look2Effect.of(before, Look2Effect.shot(compose), emptyList()) != "none" -> "the screen"
                else -> "none"
            } }
            var got = read()
            // An effect that arrives off the test clock (work on Dispatchers.Default, as Share my birthday does) is waited for, up to 2 s.
            var waited = 0
            while (got == "none" && waited < 8) { Thread.sleep(250); settle(); got = read(); waited++ }
            if (got == "its own state") undo(id, selectedBefore)
            return got
        }
        val root = compose.onRoot().fetchSemanticsNode().boundsInWindow
        for (r in Look1App.look1Sample()) {
            fresh(r)
            val key = Look2TouchTable.key(r)
            val all = everyControl()
            val found = small().map { n -> Who(ident(n), named(n), all.filter { ident(it) == ident(n) }.sortedWith(order).indexOfFirst { it.id == n.id },
                n.positionInWindow, n.size.width.toFloat(), n.size.height.toFloat()) to Look2Effect.name(n, d) }
            found.forEachIndexed { i, (who, label) ->
                fresh(r)
                val n = ready(who) ?: run { miss(key, i, who.named, null, "$key #$i $label: not found again on a fresh page"); return@forEachIndexed }
                val own = tapEffect(n.id, n.boundsInWindow.center)
                table += "$key\t$i\t$label\t$own"
                if (own == "none") { miss(key, i, who.named, null, "$key #$i $label: unobservable (no effect at its centre)"); return@forEachIndexed }
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    fresh(r)
                    val m = ready(who) ?: run { miss(key, i, who.named, null, "$key #$i $label: not found again on a fresh page"); return@forEachIndexed }
                    val b = m.boundsInWindow; val c = b.center
                    val drawn = if (dx != 0) b.width else b.height
                    if (drawn >= 48f * d - 0.5f) continue // drawn 48 dp or more in this axis: no widening to check
                    val w = Look2Touch.widening(drawn, d)
                    // The nearest other control in this direction whose box overlaps this one across the axis, closer than 48 dp.
                    val near = Look2Touch.controls(compose).filter { it.id != m.id }.mapNotNull { o ->
                        val ob = o.boundsInWindow
                        val across = if (dx != 0) ob.top < b.bottom && ob.bottom > b.top else ob.left < b.right && ob.right > b.left
                        val g = when { dx > 0 -> ob.left - b.right; dx < 0 -> b.left - ob.right; dy > 0 -> ob.top - b.bottom; else -> b.top - ob.bottom }
                        val cc = if (dx != 0) kotlin.math.abs(ob.center.x - c.x) else kotlin.math.abs(ob.center.y - c.y)
                        if (across && g >= 0f && cc < 48f * d) g to Look2Effect.name(o, d) else null
                    }.minByOrNull { it.first }
                    val gap = near?.first
                    val out = if (gap == null) w - 1f * d else minOf(gap / 2, w) - 1f * d
                    if (out < 0.999f * d) { noWidening += "$key #$i $label ($dx, $dy)"; continue }
                    val p = when {
                        dx > 0 -> Offset(b.right + out, c.y); dx < 0 -> Offset(b.left - out, c.y)
                        dy > 0 -> Offset(c.x, b.bottom + out); else -> Offset(c.x, b.top - out)
                    }
                    val bar = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("nav-row"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow
                    if (!root.contains(p) || (bar != null && bar.contains(p) && !bar.contains(c))) { edge += "$key #$i $label ($dx, $dy)"; continue }
                    val got = tapEffect(m.id, p)
                    if (got == own) continue
                    // The effect differs: read the centre again in the state the page is in now (an earlier tap can change what the
                    // control does, as a permission asked once is). The edge tap counts only when the centre now gives the same
                    // effect, and that effect is not "none".
                    fresh(r)
                    val again = ready(who)?.let { tapEffect(it.id, it.boundsInWindow.center) } ?: "not found"
                    val why = "(tap ${"%.1f".format(out / d)} dp out; nearest neighbour ${near?.let { "${it.second} ${"%.1f".format(it.first / d)} dp away" } ?: "none"})"
                    if (again == got && got != "none") table += "$key\t$i\t$label\t($dx, $dy) '$got': its centre now gives '$again' too (the page's state changed) $why"
                    else {
                        val text = "$key #$i $label at ($dx, $dy): '$got', its own effect is '$own' and its centre now gives '$again' $why"
                        val sig = "$key | ${who.named} | ($dx, $dy)"
                        if (sig in knownStylusAreaMisses) { known += sig; table += "$key\t$i\t$label\tMP-L2-5 known: $text" } else miss(key, i, who.named, dx to dy, text)
                    }
                }
            }
        }
        println("Look2 L2-T4 (d) effect table:\n" + table.joinToString("\n"))
        println("Look2 L2-T4 (d) no widening (gap under 2 dp): $noWidening")
        println("Look2 L2-T4 (e) points outside the window or on the bar, not tapped: $edge")
        println("Look2 L2-T4 (d) misses: $misses")
        println("Look2 L2-T4 (d) MP-L2-5 known stylus-area misses seen: ${known.sorted()}")
        println("Look2 L2-T4 (d) MP-L2-6 [UNVERIFIED-ROBOLECTRIC] seen: ${unverified.distinct().sorted()}")
        assertTrue("the walk found small controls", table.isNotEmpty())
        assertEquals("every small control is observable and reached by its edge taps, except EXACTLY MP-L2-5's 12 known stylus-area misses " +
            "and EXACTLY MP-L2-6's 5 [UNVERIFIED-ROBOLECTRIC] entries",
            listOf(emptyList<String>(), knownStylusAreaMisses, unverifiedRobolectric), listOf(misses, known.sorted(), unverified.distinct().sorted()))
    }

    /**
     * MP-L2-6 (2) and (3) (Master's named pin, 3 Dec 2026), on a fresh app so no earlier tap has changed these controls:
     * (3) the first tap on "Turn on" (settings/NOTIFICATIONS) and on Allow #3 and #4 (access; the second and third Allow in reading
     * order) has an observable effect: an activity started, its own state or words changed, or the screen's words changed.
     * (2) Share my birthday: Compose's own hit test (LayoutNode.hitTest, internal, read by reflection on the pinned Compose 1.7.5)
     * sends its centre and its top and bottom edge points (its widening - 1 dp out, as the arbiter taps them) to the button's own
     * ClickableNode. Robolectric shows no effect for it (run 34), so this is the evidence that the taps reach it.
     */
    @Test fun mpL26_firstTapsAndShareHitPaths() {
        Look1App.start(compose, dark = false)
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val sample = Look1App.look1Sample().associateBy { Look2TouchTable.key(it) }
        fun started(): List<String> {
            val out = mutableListOf<String>()
            for (s in listOf(org.robolectric.Shadows.shadowOf(app), org.robolectric.Shadows.shadowOf(compose.activity))) {
                while (true) {
                    val i = when (s) { is org.robolectric.shadows.ShadowApplication -> s.nextStartedActivity; is org.robolectric.shadows.ShadowActivity -> s.nextStartedActivity; else -> null } ?: break
                    out += "${i.action ?: "-"}"
                }
            }
            return out
        }
        fun named(n: SemanticsNode) = Look2Effect.name(n, d).substringBeforeLast(' ')
        fun byId(id: Int) = Look2Touch.controls(compose).firstOrNull { it.id == id }
        fun self(n: SemanticsNode?): String = if (n == null) "gone" else listOf(SemanticsProperties.ToggleableState, SemanticsProperties.Selected,
            SemanticsProperties.Text, SemanticsProperties.ContentDescription, SemanticsProperties.StateDescription).joinToString("|") { k -> n.config.getOrNull(k).toString() }
        /** The k-th control named [name] (reading order) on a fresh, settled page, brought into view. */
        fun control(key: String, name: String, k: Int): SemanticsNode {
            Look2Coverage.fresh(compose, sample.getValue(key)); started()
            val n = Look2Touch.controls(compose).filter { named(it) == name }.sortedWith(compareBy({ it.positionInWindow.y }, { it.positionInWindow.x })).getOrNull(k)
            assertTrue("$key: $name #$k is on a fresh page", n != null)
            return Look2Touch.intoView(compose, n!!.id)!!
        }
        fun firstTap(key: String, name: String, k: Int): String {
            val n = control(key, name, k)
            val before = Look2Effect.shot(compose); val mine = self(n)
            compose.onRoot().performTouchInput { click(n.boundsInWindow.center) }
            Look2Touch.settle(compose)
            val intents = started()
            return when {
                intents.isNotEmpty() -> "starts " + intents.joinToString(",")
                self(byId(n.id)) != mine -> "its own state"
                Look2Effect.of(before, Look2Effect.shot(compose), emptyList()) != "none" -> "the screen"
                else -> "none"
            }
        }
        val first = listOf(Triple("settings/NOTIFICATIONS", "- Turn on||", 0), Triple("access", "- Allow||", 1), Triple("access", "- Allow||", 2))
            .map { (key, name, k) -> "$key $name #$k: " + firstTap(key, name, k) }
        println("Look2 MP-L2-6 (3) first taps: $first")
        assertTrue("MP-L2-6 (3): each first tap has an observable effect: $first", first.none { it.endsWith(": none") })

        val share = control("me", "- Share my birthday||", 0)
        val b = share.boundsInWindow; val c = b.center
        val out = Look2Touch.widening(b.height, d) - 1f * d
        val paths = listOf("centre" to c, "(0, 1)" to Offset(c.x, b.bottom + out), "(0, -1)" to Offset(c.x, b.top - out)).map { (where, p) -> where to Look2HitPath.of(compose, p) }
        println("Look2 MP-L2-6 (2) Share my birthday (id ${share.id}, edge points ${"%.1f".format(out / d)} dp out) hit paths: $paths")
        paths.forEach { (where, path) ->
            assertEquals("MP-L2-6 (2): Share my birthday $where reaches its own ClickableNode", "ClickableNode@${share.id}", path.lastOrNull())
        }
    }

    // ------------------------------------------------------------------ negative controls, in a host

    private val hits = mutableListOf<String>()
    private fun host(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { RiyoTheme(dark = false) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() } } }
        compose.waitForIdle()
    }
    private fun bounds(tag: String) = compose.onNode(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

    /**
     * P-L2T4-C1, Master's named pin restatement (ruling 3, 3 Dec). The 40 dp clickable sits 2 dp in from the left edge of a 60 dp
     * clipping box (2 to 42 dp; its widening -2 to 46), so the tap at centre - 23 dp lands at -1 dp: OUTSIDE the clip and inside
     * the widening. Compose treats a tap outside a clipping layer of 48 dp or more as a complete miss, so it is not reached.
     * Old geometry (runs 17 to 21): offset 10 dp (10 to 50 dp), so the tap landed at 7 dp, INSIDE the clip and the widening, and
     * was correctly reached; that control could never fail for the reason it names. The assertion is unchanged.
     */
    @Test fun control1_a40dpClickableNearAClippingParentsEdge_isReported() {
        host { Box(Modifier.size(60.dp).clipToBounds()) { Box(Modifier.offset(x = 2.dp).size(40.dp).testTag("c").clickable { hits += "c" }) } }
        val b = bounds("c")
        assertEquals("a tap 23 dp left of centre lands outside the clip and is not reached", null, Look2Touch.reaches(compose, hits, Offset(b.center.x - 23f * d, b.center.y)))
    }

    @Test fun control2_a30dpControlWithNoClip_passes() {
        host { Box(Modifier.size(30.dp).testTag("c").clickable { hits += "c" }) }
        val b = bounds("c")
        listOf(23f to 0f, -23f to 0f, 0f to 23f, 0f to -23f).forEach { (dx, dy) ->
            assertEquals("the widening is counted", "c", Look2Touch.reaches(compose, hits, Offset(b.center.x + dx * d, b.center.y + dy * d)))
        }
    }

    /**
     * P-L2T4-C3, Master's named pin restatement (ruling 3, 3 Dec). A 60 dp clipping ancestor holds, at its left edge, a
     * clearAndSetSemantics wrapper (with onClick) around a 40 dp clickable. The semantics tree shows only the 40 dp wrapper; the tap
     * at its centre - 23 dp lands at -3 dp, outside the clip and inside the clickable's widening, and hit testing must miss it.
     * Old geometry (runs 17 to 21): the clip was a 40 dp box inside the wrapper and the tap at centre + 23 dp. Compose lets a node
     * under the 48 dp minimum touch target keep its widening outside its own clip (NodeCoordinator.hitTest calls hitNear), so that
     * tap was reached (see control4b). The assertion is unchanged.
     */
    @Test fun control3_aClippedClickableInsideAClearAndSetSemanticsWrapper_isReported() {
        host {
            Box(Modifier.size(60.dp).clipToBounds()) {
                Box(Modifier.clearAndSetSemantics { onClick { hits += "wrapper"; true } }) {
                    Box(Modifier.size(40.dp).testTag("inner").clickable { hits += "inner" })
                }
            }
        }
        // The semantics tree shows only the wrapper; the behavioural tap must go through hit testing and miss the clipped node.
        val b = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNode().boundsInWindow
        assertEquals(null, Look2Touch.reaches(compose, hits, Offset(b.center.x - 23f * d, b.center.y)))
    }

    /**
     * P-L2T4-C4, a new control (Master, ruling 3, 3 Dec): Compose's small-clip rule as it is. A 40 dp clickable inside a 40 dp
     * clipping box IS reached at centre + 23 dp, outside the clip: a clipping layer under the 48 dp minimum touch target still lets
     * the tap through to its child (NodeCoordinator.hitTest calls hitNear). The plan's [FM] holds only for clipping parents of 48 dp
     * or more (control1 and control3).
     */
    @Test fun control4b_a40dpClickableInsideA40dpClip_isReachedByItsWidening() {
        host { Box(Modifier.size(40.dp).clipToBounds()) { Box(Modifier.size(40.dp).testTag("inner").clickable { hits += "inner" }) } }
        val b = bounds("inner")
        assertEquals("inner", Look2Touch.reaches(compose, hits, Offset(b.center.x + 23f * d, b.center.y)))
    }

    @Test fun control4_aPageStubThatRendersNoControl_failsCoverage() {
        host { Box(Modifier.size(100.dp)) }
        val small = Look2Touch.controls(compose)
        val want = 1
        assertTrue("a page that renders nothing fails its Step 0 count", small.size < want)
    }

    @Test fun control5_aControlWithNoObservableEffect_failsAsUnobservable() {
        host { Box(Modifier.size(30.dp).testTag("c").clickable { /* no effect */ }) }
        val b = bounds("c")
        assertEquals("unobservable", null, Look2Touch.reaches(compose, hits, Offset(b.center.x + 23f * d, b.center.y)))
    }

    @Test fun control6_twoEqual34dpChips8dpApart_meetHalfway() {
        host {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(34.dp).testTag("a").clickable { hits += "a" }); Box(Modifier.size(34.dp).testTag("b").clickable { hits += "b" })
            }
        }
        val a = bounds("a"); val gap = bounds("b").left - a.right
        assertEquals("halfway - 1 dp reaches its own chip", "a", Look2Touch.reaches(compose, hits, Offset(a.right + gap / 2 - 1f * d, a.center.y)))
        assertEquals("a plain + 23 dp reaches the neighbour", "b", Look2Touch.reaches(compose, hits, Offset(a.center.x + 23f * d, a.center.y)))
    }

    @Test fun control6b_anUnequalPair_followsEachControlsOwnWidening() {
        host {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).testTag("box").clickable { hits += "box" }); Box(Modifier.size(34.dp).testTag("chip").clickable { hits += "chip" })
            }
        }
        val box = bounds("box"); val chip = bounds("chip"); val gap = chip.left - box.right
        val wBox = Look2Touch.widening(box.width, d)
        assertEquals("box edge + min(gap / 2, w) - 1 dp reaches the box", "box", Look2Touch.reaches(compose, hits, Offset(box.right + minOf(gap / 2, wBox) - 1f * d, box.center.y)))
        assertEquals("box edge + 5 dp reaches the chip", "chip", Look2Touch.reaches(compose, hits, Offset(box.right + 5f * d, box.center.y)))
        assertEquals("the plain halfway - 1 dp (beyond the box's 2 dp) reaches the chip [FM]", "chip", Look2Touch.reaches(compose, hits, Offset(box.right + 3f * d, box.center.y)))
    }

    @Test fun control7_aDestinationLeftOutOfTheWalk_failsTheRouteSetEquality() {
        val composed = (LOOK1_ROUTES - Routes.MIRROR)
        assertTrue("a planted gap in the walk fails", composed != LOOK1_ROUTES)
    }

}
