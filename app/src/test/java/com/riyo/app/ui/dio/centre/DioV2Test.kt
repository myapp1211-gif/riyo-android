package com.riyo.app.ui.dio.centre

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.CentreApp
import com.riyo.app.domain.engine.CentreCategoryEntry
import com.riyo.app.domain.engine.CentreDashboard
import com.riyo.app.domain.engine.CentreData
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.engine.CommPerson
import com.riyo.app.domain.engine.CommunicationApps
import com.riyo.app.domain.engine.CommunicationModel
import com.riyo.app.domain.engine.CommunicationView
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.ui.Routes
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule as JRule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * DIO V2 (25 Oct 2026, ledger OWNER-UX-V2-DIRECTIVE-1025): the Dio Centre states only awareness (Unseen, Needs awareness), never a
 * total, an app count or a category count on its front; it tells the truth when Riyo cannot read notifications; Forget and Undo stay
 * one tap from it; Hide names is obeyed in the chat view; Riyo's rules never say "mute"; targets are 48 dp; nothing clips at 1.6x
 * text; a wide window gets a centred column.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class DioV2Test {
    @get:JRule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = 1_760_000_000_000L

    private fun note(id: Long, pkg: String, app: String, sender: String?, level: PriorityLevel = PriorityLevel.NORMAL) = RiyoNotification(
        id = id, key = "k$id", packageName = pkg, appName = app, title = "SECRET-TITLE", text = "SECRET-BODY", sender = sender, postedAt = now - id * 60_000,
        category = Category.PERSONAL, score = 0, level = level, reasons = emptyList(), isRead = false, isPinned = false, feedback = 0, isDemo = false,
    )

    private val wa = CentreApp("com.whatsapp", "WhatsApp", total = 3301, unseen = 3, needAwareness = 1, latestAt = now - 60_000, ids = listOf(1, 2, 3), unseenIds = listOf(1, 2))
    private val bank = CentreApp("com.bank", "Revolut", total = 97, unseen = 0, needAwareness = 0, latestAt = now - 240_000, ids = listOf(4), unseenIds = emptyList())
    private val personal = CentreCategoryEntry(Category.PERSONAL, total = 3301, unseen = 3, apps = listOf(wa))
    private val dash = CentreDashboard(total = 3398, unseen = 3, appCount = 97, categoryCount = 10, needAwareness = 1)

    private fun state(paused: Boolean = false, empty: Boolean = false, hide: Boolean = false) = CentreState(
        loaded = true, now = now, hideNames = hide, paused = paused,
        data = if (empty) CentreData(emptyList(), emptyList(), CentreDashboard(0, 0, 0, 0, 0), emptyList(), 7)
        else CentreData(listOf(wa, bank), listOf(personal), dash, listOf(note(1, "com.whatsapp", "WhatsApp", "Priya")), 7),
    )

    private fun front(s: CentreState = state(), v: VisibilityState = VisibilityState.OBSERVING, tab: CentreTab = CentreTab.APPS,
                      font: Float? = null, onNav: (String) -> Unit = {}, fix: (String) -> Unit = {}) = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides if (font != null) Density(d.density, font) else d) {
            RiyoTheme(dark = false) {
                var f by remember { mutableStateOf(CentreFilter.ALL) }
                CentreHomeContent(s, 2, f, { f = it }, tab, {}, {}, {}, {}, onNav, {}, visibility = v, onFixVisibility = fix)
            }
        }
    }

    private fun texts(): List<String> {
        val out = ArrayList<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            n.children.forEach(::walk)
        }
        compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }

    // ---------------------------------------------------------------- no totals, awareness states present

    @Test fun theCentreFrontCarriesNoTotalNoAppCountNoCategoryCount() {
        front()
        val all = texts().joinToString(" | ")
        listOf("3301", "3398", "97").forEach { assertFalse("the Centre front must not show '$it': $all", all.contains(it)) }
        assertFalse("no 'N notifications / N apps / N categories' anywhere: $all", Regex("""\d+\s+(notifications?|apps?|categories)""").containsMatchIn(all))
        assertFalse("no Dashboard door on the front", all.contains("Dashboard"))
        assertFalse("the chip 'All' has no number", texts().any { Regex("""^All\s*\d""").containsMatchIn(it) })
    }

    @Test fun theAwarenessStatesAreThere_unseenAndNeedsAwareness_withTheirCounts() {
        front()
        compose.onNodeWithText(CentreText.NEW).assertIsDisplayed()
        compose.onNodeWithText(CentreText.NEED_AWARENESS).assertIsDisplayed()
        assertEquals("Unseen", CentreText.NEW)
        // the two decision counts are still shown on their chips
        assertTrue(texts().any { it == "3" })
        assertTrue(texts().any { it == "1" })
    }

    @Test fun theTileSaysItsAwarenessStateNotATotal() {
        front()
        compose.onNodeWithContentDescription("WhatsApp, 3 unseen, needs awareness").assertIsDisplayed()
        compose.onNodeWithContentDescription("Revolut, all seen").assertIsDisplayed()
    }

    @Test fun categoryRowsCarryUnseenOnly() {
        front(tab = CentreTab.CATEGORIES)
        compose.onNodeWithContentDescription("Personal, 3 unseen").assertIsDisplayed()
        assertFalse(texts().any { Regex("""\d+\s+(notifications?|apps?)""").containsMatchIn(it) })
    }

    @Test fun theDashboardIsOneLevelDown_underMore_andKeepsItsFigures() {
        val routes = ArrayList<String>()
        compose.setContent { RiyoTheme(dark = false) { CentreMoreContent({}, { routes += it }) } }
        compose.onNodeWithText(CentreText.DASHBOARD).performClick()
        assertEquals(listOf(CentreRoutes.DASHBOARD), routes)
    }

    // ---------------------------------------------------------------- truthful states

    @Test fun accessOffIsStatedOnTheCentre_withTheFix_andNoCalmSentence() {
        val fixes = ArrayList<String>()
        front(state(empty = true), VisibilityState.NO_ACCESS, fix = { fixes += it })
        compose.onNodeWithText("Riyo needs notification access").assertIsDisplayed()
        compose.onNodeWithText("Turn on notification access").performClick()
        assertEquals(listOf(Routes.ACCESS), fixes)
        assertTrue(compose.onAllNodes(hasText(CentreText.NOTHING_WAITING)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun pausedIsStatedOnTheCentre_withTheFix() {
        val fixes = ArrayList<String>()
        front(state(paused = true), VisibilityState.PAUSED, fix = { fixes += it })
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onNodeWithText("Open privacy settings").performClick()
        assertEquals(listOf(Routes.PRIVACY), fixes)
    }

    @Test fun reconnectIsStated() {
        front(state(), VisibilityState.DISCONNECTED)
        compose.onNodeWithText("Riyo needs to reconnect").assertIsDisplayed()
    }

    @Test fun anEmptyCentreIsCalmOnlyWhileRiyoIsObserving() {
        front(state(empty = true), VisibilityState.OBSERVING)
        compose.onNodeWithText(CentreText.NOTHING_WAITING).assertIsDisplayed()
    }

    @Test fun noStateCardWhenObserving() {
        front()
        assertTrue(compose.onAllNodes(hasText("Paused")).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasText("Riyo needs notification access")).fetchSemanticsNodes().isEmpty())
    }

    // ---------------------------------------------------------------- Forget and Undo stay reachable

    @Test fun forgetAndUndoAreOneTapFromTheDioCentre() {
        val routes = ArrayList<String>()
        compose.setContent { RiyoTheme(dark = false) { CentreMoreContent({}, { routes += it }) } }
        listOf("What Riyo learned" to Routes.LEARNED, "Rules" to Routes.LEARNING, CentreText.APPS_AND_CHATS to Routes.APPS, "History" to Routes.HISTORY).forEach { (label, route) ->
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
            compose.onNodeWithText(label).performClick()
            assertEquals(route, routes.last())
        }
    }

    @Test fun moreNoLongerHoldsYourWeek_andPresentsNoRiyoCentre() {
        compose.setContent { RiyoTheme(dark = false) { CentreMoreContent({}, {}) } }
        assertTrue(compose.onAllNodes(hasText("Your week")).fetchSemanticsNodes().isEmpty())
        assertTrue(texts().none { it == "Riyo Centre" })
    }

    // ---------------------------------------------------------------- communication view: Riyo's words, Hide names, fallback

    private fun rule(sender: String, action: RuleAction) =
        Rule(id = sender.hashCode().toLong(), scope = RuleScope.SENDER, action = action, packageName = "com.whatsapp", sender = sender, label = sender, createdAt = 1L)

    private fun view(hide: Boolean, rules: List<Rule> = emptyList(), notes: List<RiyoNotification> = listOf(note(1, "com.whatsapp", "WhatsApp", "Priya"))) =
        CommunicationModel.of("com.whatsapp", "WhatsApp", AppAttention.NORMAL, rules, notes, hide) { true }

    @Test fun theModelNamesNobodyWhenHideNamesIsOn() {
        val v = view(hide = true, rules = listOf(rule("Priya", RuleAction.QUIET)))
        assertTrue(v.hiddenNames && v.appLevelOnly && v.needs.isEmpty() && v.quiet.isEmpty())
    }

    @Test fun theModelFallsBackToTheWholeAppWhenNoChatCanBeToldApart() {
        val v = view(hide = false, notes = listOf(note(1, "com.whatsapp", "WhatsApp", null)))
        assertTrue(v.appLevelOnly)
    }

    @Test fun theModelListsPeopleAndTheirRiyoRules() {
        val v = view(hide = false, rules = listOf(rule("Amma", RuleAction.QUIET)), notes = listOf(note(1, "com.whatsapp", "WhatsApp", "Priya"), note(2, "com.whatsapp", "WhatsApp", "Amma")))
        assertEquals(listOf("Priya"), v.needs.map { it.name })
        assertEquals(listOf("Amma"), v.quiet.map { it.name })
        assertEquals(AppAttention.QUIET, v.quiet.single().rule)
    }

    private fun comm(v: CommunicationView, font: Float? = null, sets: MutableList<AppAttention> = ArrayList()) = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides if (font != null) Density(d.density, font) else d) {
            RiyoTheme(dark = false) { CommunicationContent(v, loaded = true, onBack = {}, onSetRule = { sets += it }, onAdjust = {}, onOwnSettings = {}) }
        }
    }

    @Test fun theChatViewUsesRiyoWords_andNeverClaimsTheAppsOwnMute() {
        comm(view(hide = false, rules = listOf(rule("Amma", RuleAction.QUIET)), notes = listOf(note(1, "com.whatsapp", "WhatsApp", "Priya"), note(2, "com.whatsapp", "WhatsApp", "Amma"))))
        val all = texts().joinToString(" | ")
        listOf("Riyo priority", "Riyo quiet rule", "Riyo attention rule: keep out").forEach { assertTrue("missing '$it' in $all", all.contains(it)) }
        listOf("is muted", "mute detected", "Mute WhatsApp", "muted in WhatsApp").forEach { assertFalse("'$it' must never appear: $all", all.contains(it, ignoreCase = true)) }
        assertTrue(all.contains("Priya"))
    }

    @Test fun theChatViewShowsNoNamesWhenHideNamesIsOn_andSaysItIsTheWholeApp() {
        comm(view(hide = true, rules = listOf(rule("Priya", RuleAction.QUIET))))
        val all = texts().joinToString(" | ")
        assertFalse("a name leaked with Hide names on: $all", all.contains("Priya") || all.contains("SECRET"))
        assertTrue(all.contains(CommunicationText.appLevel("WhatsApp")))
    }

    @Test fun theChatViewFallsBackToTheWholeApp_withoutFakingPerChatRows() {
        comm(view(hide = false, notes = listOf(note(1, "com.whatsapp", "WhatsApp", null))))
        compose.onNodeWithText(CommunicationText.appLevel("WhatsApp")).assertIsDisplayed()
    }

    @Test fun anAppLevelChoiceIsOneTapAndReachesTheCallback() {
        val sets = ArrayList<AppAttention>()
        comm(view(hide = false), sets = sets)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(AppAttention.QUIET.label))
        compose.onNodeWithText(AppAttention.QUIET.label).performClick()
        assertEquals(listOf(AppAttention.QUIET), sets)
    }

    @Test fun theSixChatAppsAreTheKnownOnes() {
        listOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.instagram.android", "com.facebook.orca", "org.thoughtcrime.securesms")
            .forEach { assertTrue(it, CommunicationApps.isCommunication(it)) }
        assertFalse(CommunicationApps.isCommunication("com.bank"))
    }

    // ---------------------------------------------------------------- the rule names are Riyo's, in every Dio-owned source

    @Test fun theRuleNamesAreRiyoNames() {
        assertEquals("Riyo priority", AppAttention.PRIORITY.label)
        assertEquals("Riyo quiet rule", AppAttention.QUIET.label)
        assertEquals("Riyo attention rule: keep out", AppAttention.IGNORE.label)
        assertEquals("Normal", AppAttention.NORMAL.label)
        AppAttention.entries.filter { it != AppAttention.NORMAL }.forEach {
            val e = it.explain("WhatsApp")
            if (it == AppAttention.PRIORITY) assertEquals("no approved sentence exists for Priority, so none is shown", "", e)
            else assertTrue(e.contains("does not change"))
            assertFalse(it.explain("WhatsApp").contains("muted", ignoreCase = true))
        }
    }

    @Test fun noMuteWordingForAnotherAppsSettingsInDioOwnedSources() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val banned = listOf(Regex("""["']Mute \$"""), Regex("""(?i)\b(whatsapp|telegram|instagram|messenger|signal)\b[^"\n]{0,12}\bis muted"""), Regex("""(?i)mute detected"""),
            Regex("""(?i)"Mute (WhatsApp|Telegram|Instagram|Messenger|Signal)"""), Regex("""\{ Text\("(Mute|Ignore) \$"""))
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" && ("/ui/dio/" in it.invariantSeparatorsPath || it.name in setOf("AppRulesScreen.kt", "SpioScreen.kt", "NotificationDetailScreen.kt", "RuleText.kt", "AppRules.kt", "CommunicationApps.kt")) }.toList()
        assertTrue("the scan found no files", files.size > 20)
        val hits = files.flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (!l.trim().startsWith("//") && banned.any { it.containsMatchIn(l) }) "${f.name}:${i + 1} ${l.trim().take(90)}" else null } }
        assertTrue("these lines word a Riyo rule as a mute: $hits", hits.isEmpty())
    }

    // ---------------------------------------------------------------- 48 dp, 1.6x, wide window

    @Test fun everyTapTargetOnTheFrontIs48dp() {
        front()
        compose.waitForIdle()
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEachIndexed { i, n ->
            val h = n.boundsInRoot.height / compose.density.density
            val w = n.boundsInRoot.width / compose.density.density
            assertTrue("target #$i is ${h}dp high", h >= 47.5f)
            assertTrue("target #$i is ${w}dp wide", w >= 47.5f)
        }
    }

    private fun assertInsideWindow(what: String) {
        compose.waitForIdle()
        val density = compose.density.density
        val nodes = compose.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
        assertTrue("$what: nothing to check", nodes.isNotEmpty())
        nodes.forEach { n ->
            assertTrue("$what: a text node leaves the window (left=${n.boundsInRoot.left / density}dp right=${n.boundsInRoot.right / density}dp)",
                n.boundsInRoot.right / density <= 393f + 1f && n.boundsInRoot.left >= -1f)
        }
    }

    @Test fun nothingClipsAt16xText_onTheFront() { front(font = 1.6f); assertInsideWindow("front") }
    @Test fun nothingClipsAt16xText_onTheFront_withTheStateCard() { front(state(empty = true), VisibilityState.NO_ACCESS, font = 1.6f); assertInsideWindow("front+state") }
    @Test fun nothingClipsAt16xText_onMore() {
        compose.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) { RiyoTheme(dark = false) { CentreMoreContent({}, {}) } } }
        assertInsideWindow("more")
    }
    @Test fun nothingClipsAt16xText_onTheChatView() { comm(view(hide = false, notes = listOf(note(1, "com.whatsapp", "WhatsApp", "Priya"))), font = 1.6f); assertInsideWindow("chat view") }

    @Config(sdk = [34], qualifiers = "w900dp-h400dp-xxhdpi")
    @Test fun aWideWindowGetsACentredColumn_notALetterboxedPortraitStrip() {
        front()
        compose.waitForIdle()
        val d = compose.density.density
        val title = compose.onNodeWithText(CentreText.TITLE).getUnclippedBoundsInRoot()
        val rootW = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot.width / d
        assertTrue("the column must be centred (title left ${title.left}, window $rootW)", title.left.value > (rootW - 640f) / 2f - 1f)
        assertTrue("the column is at most 640 dp wide plus its gutters", title.right.value <= (rootW + 640f) / 2f + 1f)
        // and its content is not a thin strip: tiles fill the column
        compose.onNodeWithContentDescription("WhatsApp, 3 unseen, needs awareness").assertWidthIsAtLeast(100.dp)
    }

    /** Every string marked APPROVED in code must be on the approved wording list (DV-26 and CV-04b were never approved). */
    @Test fun noCodeMarkerSaysApprovedForTextOutsideTheApprovedList() {
        val approved = setOf("DV-02", "DV-03", "DV-04", "DV-04a", "DV-05", "DV-06", "DV-06a", "DV-06b", "DV-07", "DV-08", "DV-10", "DV-11", "DV-12", "DV-13",
            "DV-15", "DV-16", "DV-17", "DV-20", "DV-21", "DV-22", "DV-23", "DV-24", "CV-01", "CV-03", "CV-04", "CV-05", "CV-06")
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val bad = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            f.readLines().filter { "APPROVED wording (OWNER-DIOV2-WORDING-1029)" in it }.flatMap { l ->
                Regex("""(DV|CV)-\d+[a-z]?""").findAll(l).map { it.value }.filter { it !in approved }.map { "${f.name}: $it" }.toList()
            }
        }.toList()
        assertTrue("markers say APPROVED for ids that are not approved: $bad", bad.isEmpty())
    }
}
