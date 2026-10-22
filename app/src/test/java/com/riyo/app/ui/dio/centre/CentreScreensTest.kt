package com.riyo.app.ui.dio.centre

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.material3.Text
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.CentreApp
import com.riyo.app.domain.engine.CentreCategoryEntry
import com.riyo.app.domain.engine.CentreDashboard
import com.riyo.app.domain.engine.CentreData
import com.riyo.app.domain.engine.CentreDayGroup
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.screens.RelayNotice
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * RIYO CENTRE screens (DIO-RC-UX-001). The data layer (CentreModel / RiyoCentreViewModel) is built in parallel, so every test here
 * feeds the STATELESS content composables its own CentreState samples; only the Suggestions test uses the real view models
 * (it reuses the inputs of the old Notification Centre screen).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class CentreScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // ------------------------------------------------------------------ samples

    private val now = 1_760_000_000_000L

    private fun note(id: Long, pkg: String, app: String, category: Category, title: String, text: String, sender: String?, at: Long = now - id * 60_000, level: PriorityLevel = PriorityLevel.NORMAL, read: Boolean = false) =
        RiyoNotification(
            id = id, key = "k$id", packageName = pkg, appName = app, title = title, text = text, sender = sender, postedAt = at, category = category,
            score = 0, level = level, reasons = emptyList(), isRead = read, isPinned = false, feedback = 0, isDemo = false,
        )

    private val secret = note(1, "com.whatsapp", "WhatsApp", Category.PERSONAL, "SECRET-TITLE", "SECRET-BODY", "Priya")
    private val second = note(2, "com.whatsapp", "WhatsApp", Category.PERSONAL, "SECRET-TITLE 2", "SECRET-BODY 2", "Amma")
    private val seenOne = note(3, "com.whatsapp", "WhatsApp", Category.PERSONAL, "SECRET-TITLE 3", "SECRET-BODY 3", "Dev")
    private val bank = note(4, "com.bank", "Revolut", Category.FINANCE, "SECRET-TITLE 4", "SECRET-BODY 4", null)
    private val waItems = listOf(secret, second, seenOne)

    private val wa = CentreApp("com.whatsapp", "WhatsApp", total = 12, unseen = 3, needAwareness = 0, latestAt = now - 60_000, ids = listOf(1, 2, 3), unseenIds = listOf(1, 2))
    private val waPage = CentreApp("com.whatsapp", "WhatsApp", total = 3, unseen = 2, needAwareness = 1, latestAt = now - 60_000, ids = listOf(1, 2, 3), unseenIds = listOf(1, 2))
    private val rev = CentreApp("com.bank", "Revolut", total = 1, unseen = 1, needAwareness = 0, latestAt = now - 240_000, ids = listOf(4), unseenIds = listOf(4))
    private val longName = CentreApp("com.long", "A Very Long Application Name Indeed", total = 120, unseen = 100, needAwareness = 0, latestAt = now - 900_000, ids = listOf(9), unseenIds = listOf(9))

    private val money = CentreCategoryEntry(Category.FINANCE, total = 1, unseen = 1, apps = listOf(rev))
    private val personal = CentreCategoryEntry(Category.PERSONAL, total = 3, unseen = 2, apps = listOf(waPage))

    private val dashboard = CentreDashboard(total = 4, unseen = 3, appCount = 2, categoryCount = 2, needAwareness = 1)

    private fun state(apps: List<CentreApp> = listOf(waPage, rev), hide: Boolean = false, loaded: Boolean = true) = CentreState(
        loaded = loaded, now = now, hideNames = hide,
        data = CentreData(apps, listOf(money, personal), dashboard, waItems + bank, 7),
    )

    private fun group(items: List<RiyoNotification>) = listOf(CentreDayGroup("Today", items))

    // ------------------------------------------------------------------ helpers

    private fun shown(): List<String> {
        val out = ArrayList<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            n.children.forEach(::walk)
        }
        compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }

    private fun assertNoSecrets() {
        val t = shown().joinToString(" | ")
        assertTrue("a title or body leaked into a collapsed Centre surface: $t", !t.contains("SECRET"))
    }

    private val bannedNames = Regex("""\b(Situations|Threads|Changes|Fio|Lio|Mio|Rio|Pio|Tio)\b""")
    private val bannedLanguage = Regex("""(?i)\b(scores?|streaks?|productivity)\b""")
    private fun assertNoBanned(where: String) {
        val t = shown()
        t.forEach { s ->
            assertTrue("$where: DIO concept name in Centre copy: \"$s\"", !bannedNames.containsMatchIn(s))
            assertTrue("$where: score language in Centre copy: \"$s\"", !bannedLanguage.containsMatchIn(s))
        }
    }

    private fun home(
        s: CentreState = state(), suggestions: Int = 2, filter: CentreFilter = CentreFilter.ALL, tab: CentreTab = CentreTab.APPS,
        onApp: (CentreApp) -> Unit = {}, onCategory: (Category) -> Unit = {}, onNav: (String) -> Unit = {}, onClear: (CentreClearScope) -> Unit = {},
    ) = compose.setContent {
        RiyoTheme(dark = false) {
            var f by remember { mutableStateOf(filter) }
            CentreHomeContent(s, suggestions, f, { f = it }, tab, {}, {}, onApp, onCategory, onNav, onClear)
        }
    }

    private fun appPage(
        s: CentreState = state(), category: Category? = null, onOpen: (RiyoNotification) -> Unit = {}, onMark: (RiyoNotification) -> Unit = {},
        onClear: (CentreClearScope) -> Unit = {}, items: List<RiyoNotification> = waItems,
    ) = compose.setContent {
        RiyoTheme(dark = false) {
            CentreAppPageContent(s, "com.whatsapp", category, group(items), CentreFilter.ALL, {}, {}, onOpen, onMark, onClear, needsAwareness = { it.id == 2L })
        }
    }

    /** The sheet slides in its own window: press its button by action, not by a touch at a moving position. */
    private fun confirmClear() {
        compose.waitForIdle()
        compose.onNodeWithText(CentreText.CLEAR_CONFIRM).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    // ------------------------------------------------------------------ Centre home

    @Test fun homeShowsAnIconTileWithCountsAndNeverATitleOrBody() {
        home(state(listOf(wa, rev)))
        compose.onNodeWithContentDescription("WhatsApp, 12 notifications, 3 unseen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Revolut, 1 notification, 1 unseen").assertIsDisplayed()
        compose.onNodeWithText("12 notifications").assertIsDisplayed()
        compose.onNodeWithText(CentreText.TITLE).assertIsDisplayed()
        assertNoSecrets()
    }

    @Test fun homeHeaderDoorsOpenTheirRoutesAndSuggestionsCarriesItsCount() {
        val routes = ArrayList<String>()
        home(suggestions = 7, onNav = { routes += it })
        compose.onNodeWithText("7").assertIsDisplayed()
        listOf(CentreText.SEARCH to CentreRoutes.SEARCH, CentreText.DASHBOARD to CentreRoutes.DASHBOARD, CentreText.SUGGESTIONS to CentreRoutes.SUGGESTIONS, CentreText.MORE to CentreRoutes.MORE)
            .forEach { (label, route) -> compose.onNodeWithText(label).performClick(); assertEquals(route, routes.last()) }
    }

    @Test fun anAppTileOpensThatApp() {
        val opened = ArrayList<String>()
        home(onApp = { opened += it.pkg })
        compose.onNodeWithContentDescription("WhatsApp, 3 notifications, 2 unseen, 1 need awareness").performClick()
        assertEquals(listOf("com.whatsapp"), opened)
    }

    @Test fun categoriesTabListsTheCanonicalNamesAndOpensOne() {
        val opened = ArrayList<Category>()
        home(tab = CentreTab.CATEGORIES, onCategory = { opened += it })
        compose.onNodeWithText("Money").assertIsDisplayed()
        compose.onNodeWithText("Personal").assertIsDisplayed()
        compose.onNodeWithContentDescription("Money, 1 notification, 1 unseen, 1 app").performClick()
        assertEquals(listOf(Category.FINANCE), opened)
        val t = shown().joinToString(" | ")
        listOf("Messages", "Payments", "Food").forEach { assertTrue("$it is not a category | $t", !t.contains(it)) }
    }

    @Test fun anEmptyCentreSaysSoCalmly() {
        home(CentreState(loaded = true, now = now))
        compose.onNodeWithText(CentreText.EMPTY).assertIsDisplayed()
    }

    @Test fun aCentreThatHasNotLoadedIsLoadingNotEmpty() {
        home(CentreState(loaded = false))
        compose.onNodeWithText(CentreText.LOADING).assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasText(CentreText.EMPTY)).fetchSemanticsNodes().isEmpty())
    }

    // ------------------------------------------------------------------ app page

    @Test fun appPageRowsShowOnlyWhoKindAndTime() {
        appPage()
        compose.onNodeWithText("Priya").assertIsDisplayed()
        compose.onNodeWithText("Amma").assertIsDisplayed()
        compose.onNodeWithText("WhatsApp").assertIsDisplayed()
        assertTrue(shown().any { it.contains("Notification") || it.contains("Message") })
        assertNoSecrets()
    }

    @Test fun appPageDistinguishesNewSeenAndNeedAwareness() {
        appPage()
        val t = shown()
        assertTrue("New row | $t", t.any { it.startsWith("Message, Priya, ") && it.endsWith(", New") })
        assertTrue("New and Need awareness row | $t", t.any { it.startsWith("Message, Amma, ") && it.endsWith(", New · Need awareness") })
        assertTrue("Seen row stays listed | $t", t.any { it.startsWith("Message, Dev, ") && it.endsWith(", Seen") })
    }

    @Test fun hideNamesSwapsThePersonForTheApp() {
        appPage(state(hide = true))
        assertTrue(compose.onAllNodes(hasText("Priya")).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasText("Amma")).fetchSemanticsNodes().isEmpty())
        // the app is already the header, and with Hide names a row names no person either
        assertTrue(shown().none { it.contains("Priya") || it.contains("Amma") || it.contains("Dev") })
        compose.onNodeWithText("WhatsApp").assertIsDisplayed()
        assertNoSecrets()
    }

    @Test fun openingARowAsksToOpenItsDetail() {
        val opened = ArrayList<Long>()
        appPage(onOpen = { opened += it.id })
        compose.onNodeWithText("Priya").performClick()
        assertEquals(listOf(1L), opened)
    }

    // ------------------------------------------------------------------ clear / confirmation

    @Test fun clearOneNotificationNeedsNoConfirmation() {
        val scopes = ArrayList<Long>()
        appPage(onMark = { scopes += it.id })
        compose.onAllNodes(hasText(CentreText.MARK_SEEN)).onFirst().performClick()
        assertEquals(listOf(1L), scopes)
        assertTrue(compose.onAllNodes(hasText(CentreText.CLEAR_BODY)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun clearAnAppAsksFirstAndSaysWhatItDoes() {
        val scopes = ArrayList<CentreClearScope>()
        appPage(onClear = { scopes += it })
        compose.onNodeWithText(CentreText.CLEAR).performClick()
        compose.onNodeWithText("Clear 2 unseen notifications from WhatsApp?").assertIsDisplayed()
        compose.onNodeWithText("This marks them seen in Riyo and removes Riyo's own notifications for them. They stay in History. Your phone's own notifications aren't touched.").assertIsDisplayed()
        assertTrue("nothing is cleared before the answer", scopes.isEmpty())
        compose.onNodeWithText(CentreText.CANCEL).performClick()
        assertTrue(scopes.isEmpty())
        compose.onNodeWithText(CentreText.CLEAR).performClick()
        confirmClear()
        assertEquals(listOf<CentreClearScope>(CentreClearScope.App("com.whatsapp", null)), scopes)
    }

    @Test fun clearAnAppThroughACategoryKeepsTheCategory() {
        val scopes = ArrayList<CentreClearScope>()
        appPage(state(), category = Category.PERSONAL, onClear = { scopes += it })
        compose.onNodeWithText(CentreText.CLEAR).performClick()
        compose.onNodeWithText("Clear 2 unseen notifications from WhatsApp in Personal?").assertIsDisplayed()
        confirmClear()
        assertEquals(listOf<CentreClearScope>(CentreClearScope.App("com.whatsapp", Category.PERSONAL)), scopes)
    }

    @Test fun clearACategoryAsksFirst() {
        val scopes = ArrayList<CentreClearScope>()
        compose.setContent {
            RiyoTheme(dark = false) { CentreCategoryAppsContent(state(), Category.FINANCE, {}, {}, { scopes += it }) }
        }
        compose.onNodeWithText(CentreText.CLEAR).performClick()
        compose.onNodeWithText("Clear 1 unseen notification in Money?").assertIsDisplayed()
        assertTrue(scopes.isEmpty())
        confirmClear()
        assertEquals(listOf<CentreClearScope>(CentreClearScope.CategoryScope(Category.FINANCE)), scopes)
    }

    @Test fun clearAllAsksFirst() {
        val scopes = ArrayList<CentreClearScope>()
        home(onClear = { scopes += it })
        compose.onNodeWithText("Clear all").performClick()
        compose.onNodeWithText("Clear 3 unseen notifications?").assertIsDisplayed()
        assertTrue(scopes.isEmpty())
        confirmClear()
        assertEquals(listOf<CentreClearScope>(CentreClearScope.All), scopes)
    }

    @Test fun nothingToClearOffersNoClear() {
        val calm = state(listOf(wa.copy(unseen = 0, unseenIds = emptyList())))
        compose.setContent { RiyoTheme(dark = false) { CentreHomeContent(calm.copy(data = calm.data.copy(dashboard = dashboard.copy(unseen = 0))), 0, CentreFilter.ALL, {}, CentreTab.APPS, {}, {}, {}, {}, {}, {}) } }
        assertTrue(compose.onAllNodes(hasText("Clear all")).fetchSemanticsNodes().isEmpty())
    }

    // ------------------------------------------------------------------ navigation: category -> app -> detail -> back

    @Test fun categoryToAppToDetailAndBack() {
        lateinit var nc: NavHostController
        compose.setContent {
            RiyoTheme(dark = false) {
                nc = rememberNavController()
                val s = state()
                NavHost(nc, startDestination = CentreRoutes.HOME_PATTERN) {
                    composable(CentreRoutes.HOME_PATTERN, arguments = listOf(navArgument(CentreRoutes.ARG_FILTER) { type = NavType.StringType; nullable = true; defaultValue = null })) {
                        var tab by rememberSaveable { mutableStateOf(CentreTab.APPS) }
                        CentreHomeContent(s, 0, CentreFilter.ALL, {}, tab, { tab = it }, {}, {}, { nc.navigate(CentreRoutes.category(it)) }, {}, {})
                    }
                    composable(CentreRoutes.CATEGORY_PATTERN, arguments = listOf(
                        navArgument(CentreRoutes.ARG_NAME) { type = NavType.StringType },
                        navArgument(CentreRoutes.ARG_FILTER) { type = NavType.StringType; nullable = true; defaultValue = null },
                    )) { e ->
                        val cat = parseCategory(e.arguments?.getString(CentreRoutes.ARG_NAME))
                        CentreCategoryAppsContent(s, cat, { nc.popBackStack() }, { a -> nc.navigate(CentreRoutes.app(a.pkg, cat)) }, {})
                    }
                    composable(CentreRoutes.APP_PATTERN, arguments = listOf(
                        navArgument(CentreRoutes.ARG_PKG) { type = NavType.StringType },
                        navArgument(CentreRoutes.ARG_CATEGORY) { type = NavType.StringType; nullable = true; defaultValue = null },
                        navArgument(CentreRoutes.ARG_FILTER) { type = NavType.StringType; nullable = true; defaultValue = null },
                    )) { e ->
                        val pkg = e.arguments?.getString(CentreRoutes.ARG_PKG).orEmpty()
                        CentreAppPageContent(s, pkg, parseCategory(e.arguments?.getString(CentreRoutes.ARG_CATEGORY)), group(waItems), CentreFilter.ALL, {},
                            { nc.popBackStack() }, { n -> nc.navigate("detail/${n.id}") }, {}, {})
                    }
                    composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                        Text("DETAIL ${e.arguments?.getLong("id")}")
                    }
                }
            }
        }
        // Home -> Categories tab -> Personal
        compose.onNodeWithText(CentreText.CATEGORIES).performClick()
        compose.onNodeWithContentDescription("Personal, 3 notifications, 2 unseen, 1 app").performClick()
        // Category -> its app
        compose.onNodeWithText("Personal").assertIsDisplayed()
        compose.onNodeWithContentDescription("WhatsApp, 3 notifications, 2 unseen, 1 need awareness").performClick()
        // App page (limited to the category) -> one notification -> its detail
        compose.onNodeWithText("in Personal", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Priya").performClick()
        compose.onNodeWithText("DETAIL 1").assertIsDisplayed()
        // Back is one level each time
        compose.runOnUiThread { nc.popBackStack() }
        compose.onNodeWithText("Priya").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("WhatsApp, 3 notifications, 2 unseen, 1 need awareness").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(CentreText.TITLE).assertIsDisplayed()
    }

    @Test fun routesRoundTripTheirArguments() {
        assertEquals("dio/centre", CentreRoutes.home())
        assertEquals("dio/centre?filter=UNSEEN", CentreRoutes.home(CentreFilter.UNSEEN))
        assertEquals("dio/centre/app/com.whatsapp", CentreRoutes.app("com.whatsapp"))
        assertEquals("dio/centre/app/com.whatsapp?category=FINANCE&filter=UNSEEN", CentreRoutes.app("com.whatsapp", Category.FINANCE, CentreFilter.UNSEEN))
        assertEquals("dio/centre/cat/NEWS", CentreRoutes.category(Category.NEWS))
        assertEquals(Category.NEWS, parseCategory("NEWS"))
        assertEquals(null, parseCategory("Messages"))
        assertEquals(CentreFilter.ALL, parseFilter("nonsense"))
    }

    // ------------------------------------------------------------------ dashboard, search, more

    @Test fun dashboardIsTilesWithCountsOnly() {
        val routes = ArrayList<String>()
        compose.setContent { RiyoTheme(dark = false) { CentreDashboardContent(state(), {}, { routes += it }) } }
        listOf("All notifications, 4", "Unseen, 3", "Apps, 2", "Categories, 2", "Need awareness, 1").forEach {
            compose.onNodeWithContentDescription(it).assertIsDisplayed()
        }
        compose.onNodeWithContentDescription("Unseen, 3").performClick()
        compose.onNodeWithContentDescription("Categories, 2").performClick()
        compose.onNodeWithContentDescription("Need awareness, 1").performClick()
        assertEquals(listOf(CentreRoutes.home(CentreFilter.UNSEEN), CentreRoutes.CATEGORIES, CentreRoutes.home(CentreFilter.NEED_AWARENESS)), routes)
    }

    @Test fun searchResultsAreMaskedRows() {
        val opened = ArrayList<Long>()
        compose.setContent { RiyoTheme(dark = false) { CentreSearchContent(state(), "secret", {}, listOf(secret, bank), {}, { opened += it.id }) } }
        compose.onNodeWithText("2 found").assertIsDisplayed()
        compose.onNodeWithText("Priya").assertIsDisplayed()
        assertNoSecrets()
        compose.onNodeWithText("Priya").performClick()
        assertEquals(listOf(1L), opened)
    }

    @Test fun searchWithHideNamesShowsTheApp() {
        compose.setContent { RiyoTheme(dark = false) { CentreSearchContent(state(hide = true), "secret", {}, listOf(secret), {}, {}) } }
        assertTrue(compose.onAllNodes(hasText("Priya")).fetchSemanticsNodes().isEmpty())
        assertNoSecrets()
    }

    @Test fun moreKeepsHistoryRulesModesSettingsAndTheGapsLog() {
        val routes = ArrayList<String>()
        val gap = BlindPeriod(id = 1, start = now - 3 * 3_600_000, end = now - 2 * 3_600_000, reason = "no_access")
        compose.setContent { RiyoTheme(dark = false) { CentreMoreContent(listOf(gap), 0L, {}, { routes += it }) } }
        compose.onNodeWithText("Riyo couldn't see notifications between", substring = true).assertIsDisplayed()
        listOf("Your week" to Routes.MIRROR, "History" to Routes.HISTORY, "What Riyo learned" to Routes.LEARNED, "Rules" to Routes.LEARNING,
            "Modes" to Routes.MODES, "Settings" to Routes.SETTINGS).forEach { (label, route) ->
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
            compose.onNodeWithText(label).performClick()
            assertEquals(route, routes.last())
        }
    }

    @Test fun moreWithoutGapsStillShowsTheLogSayingThereAreNone() {
        compose.setContent { RiyoTheme(dark = false) { CentreMoreContent(emptyList(), 1L, {}, {}) } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(CentreText.GAPS_NONE))
        compose.onNodeWithText(CentreText.GAPS.uppercase()).assertExists()   // small-caps label
        compose.onNodeWithText("No gaps of 30 minutes or more in the last 30 days.").assertExists()
    }

    // ------------------------------------------------------------------ every screen: dark / light / large font, copy

    private val screens = listOf("home", "home-categories", "app-page", "categories", "category-apps", "dashboard", "search", "more")

    @Test fun everyScreenComposesInDarkAndLightAtLargeFontWithCleanCopy() {
        var screen by mutableStateOf(0)
        var dark by mutableStateOf(false)
        var fontScale by mutableStateOf(1.0f)
        val gap = BlindPeriod(id = 1, start = now - 3 * 3_600_000, end = now - 2 * 3_600_000, reason = "no_access")
        val s = state(listOf(waPage, rev, longName))
        compose.setContent {
            RiyoTheme(dark = dark) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    when (screen) {
                        0 -> CentreHomeContent(s, 2, CentreFilter.ALL, {}, CentreTab.APPS, {}, {}, {}, {}, {}, {})
                        1 -> CentreHomeContent(s, 0, CentreFilter.ALL, {}, CentreTab.CATEGORIES, {}, {}, {}, {}, {}, {})
                        2 -> CentreAppPageContent(s, "com.whatsapp", null, group(waItems), CentreFilter.ALL, {}, {}, {}, {}, {}, needsAwareness = { it.id == 2L })
                        3 -> CentreCategoriesContent(s, {}, {})
                        4 -> CentreCategoryAppsContent(s, Category.PERSONAL, {}, {}, {})
                        5 -> CentreDashboardContent(s, {}, {})
                        6 -> CentreSearchContent(s, "a", {}, waItems + bank, {}, {})
                        else -> CentreMoreContent(listOf(gap), 0L, {}, {})
                    }
                }
            }
        }
        for (d in listOf(false, true)) for (f in listOf(1.0f, 1.6f)) for (i in screens.indices) {
            compose.runOnUiThread { dark = d; fontScale = f; screen = i }
            compose.waitForIdle()
            val where = "${screens[i]} dark=$d fontScale=$f"
            assertTrue("$where shows a heading | ${shown()}", shown().isNotEmpty())
            assertNoBanned(where)
            if (i != 6 && i != 7) assertNoSecrets()
            // Nothing the user can press runs off the edge of the screen (large text must wrap, not clip).
            val width = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot.width
            val doorLabels = listOf("Open Search", "Open Dashboard", "Open Suggestions", "Open More")   // the doors scroll sideways with a fade on purpose
            compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label !in doorLabels }.forEach { n ->
                assertTrue("$where: a control runs off the screen (${n.boundsInRoot})", n.boundsInRoot.left >= -1f && n.boundsInRoot.right <= width + 1f)
            }
        }
    }

    @Test fun clearSheetFitsAtLargeFont() {
        compose.setContent {
            RiyoTheme(dark = true) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                    CentreAppPageContent(state(), "com.whatsapp", null, group(waItems), CentreFilter.ALL, {}, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText(CentreText.CLEAR).performClick()
        compose.onNodeWithText(CentreText.CLEAR_CONFIRM).assertIsDisplayed()
        compose.onNodeWithText(CentreText.CANCEL).assertIsDisplayed()
        assertNoBanned("clear sheet")
    }

    // ------------------------------------------------------------------ Suggestions: the old Centre's cards, same inputs

    @Test fun suggestionsKeepTheRelayNoticeThenTheDndGuideAfterSwitchOn() {
        var dark by mutableStateOf(false)
        var fontScale by mutableStateOf(1.0f)
        compose.setContent {
            RiyoTheme(dark = dark) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    CentreSuggestionsScreen(Nav(rememberNavController()))
                }
            }
        }
        // Until the relay is switched on, its notice (A14 §2.9) is there, with the same wording as before.
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(RelayNotice.TITLE)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(CentreText.SUGGESTIONS).assertIsDisplayed()
        assertNoBanned("suggestions")
        // Dark and large text keep it readable.
        compose.runOnUiThread { dark = true; fontScale = 1.6f }
        compose.waitForIdle()
        compose.onNodeWithText(RelayNotice.TITLE).assertIsDisplayed()
        compose.runOnUiThread { dark = false; fontScale = 1.0f }
        compose.waitForIdle()
        // Switching on (the card's own action) retires the notice and offers the Do Not Disturb guide once (A14 §2.10).
        compose.onAllNodesWithText(RelayNotice.ACCEPT).onFirst().performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(RelayNotice.DND_TITLE)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodes(hasText(RelayNotice.TITLE)).fetchSemanticsNodes().isEmpty())
    }

    // ------------------------------------------------------------------ filters (fix wave 1)

    private fun note2(id: Long, pkg: String, app: String, level: PriorityLevel, read: Boolean, cat: Category = Category.PERSONAL) =
        note(id, pkg, app, cat, "SECRET-TITLE $id", "SECRET-BODY $id", null, level = level, read = read)

    /** WhatsApp: 3 items, 2 need awareness (1 of them unseen); Revolut: 1 unseen, not flagged; Shop: seen. Built by the real model. */
    private val filterState: CentreState get() = CentreState(
        loaded = true, now = now,
        data = com.riyo.app.domain.engine.CentreModel.of(
            listOf(
                note2(1, "com.whatsapp", "WhatsApp", PriorityLevel.IMPORTANT, false), note2(2, "com.whatsapp", "WhatsApp", PriorityLevel.NORMAL, false),
                note2(3, "com.whatsapp", "WhatsApp", PriorityLevel.IMPORTANT, true), note2(4, "com.bank", "Revolut", PriorityLevel.NORMAL, false, Category.FINANCE),
                note2(5, "com.shop", "Shop", PriorityLevel.NORMAL, true, Category.SHOPPING),
            ),
            now, 7,
        ),
    )

    private fun homeFiltered(filter: CentreFilter, tab: CentreTab = CentreTab.APPS, onClear: (CentreClearScope) -> Unit = {}) = compose.setContent {
        RiyoTheme(dark = false) { CentreHomeContent(filterState, 0, filter, {}, tab, {}, {}, {}, {}, {}, onClear) }
    }

    @Test fun needAwarenessChipShowsOnlyThoseAppsWithFilteredCounts() {
        homeFiltered(CentreFilter.NEED_AWARENESS)
        compose.onNodeWithContentDescription("WhatsApp, 2 notifications, 1 unseen, 2 need awareness").assertIsDisplayed()
        assertTrue(shown().none { it.startsWith("Revolut") || it.startsWith("Shop") })
        compose.onNodeWithText("2 notifications in 1 app").assertIsDisplayed()
    }

    @Test fun unseenChipShowsOnlyUnseenCounts() {
        homeFiltered(CentreFilter.UNSEEN)
        compose.onNodeWithContentDescription("WhatsApp, 2 notifications, 2 unseen, 1 need awareness").assertIsDisplayed()
        compose.onNodeWithContentDescription("Revolut, 1 notification, 1 unseen").assertIsDisplayed()
        assertTrue(shown().none { it.startsWith("Shop") })
    }

    @Test fun aTileCountEqualsTheRowsOnItsPageUnderTheSameFilter() {
        val s = filterState
        for (f in CentreFilter.entries) for (a in com.riyo.app.domain.engine.CentreModel.appsFor(s.data, f, now)) {
            assertEquals("$f ${a.pkg}", a.total, com.riyo.app.domain.engine.CentreModel.notificationsOf(s.data, a.pkg, null, f, now).size)
        }
    }

    @Test fun clearAllIsOnlyUnderAllAndMarkTheseSeenActsOnExactlyTheFilteredIds() {
        val scopes = ArrayList<CentreClearScope>()
        homeFiltered(CentreFilter.NEED_AWARENESS, onClear = { scopes += it })
        assertTrue(compose.onAllNodes(hasText("Clear all")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText(CentreText.MARK_THESE_SEEN).performClick()
        compose.onNodeWithText("Mark 1 notification seen?").assertIsDisplayed()
        compose.onNodeWithText(CentreText.CLEAR_BODY).assertIsDisplayed()
        confirmClear()
        assertEquals(listOf<CentreClearScope>(CentreClearScope.Ids(listOf(1L))), scopes)
    }

    @Test fun allChipKeepsClearAllForTheWholeCentre() {
        homeFiltered(CentreFilter.ALL)
        compose.onNodeWithText("Clear all").assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasText(CentreText.MARK_THESE_SEEN)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun categoriesViewFollowsTheFilter() {
        homeFiltered(CentreFilter.NEED_AWARENESS, tab = CentreTab.CATEGORIES)
        compose.onNodeWithContentDescription("Personal, 2 notifications, 1 unseen, 1 app").assertIsDisplayed()
        assertTrue(shown().none { it.startsWith("Money") || it.startsWith("Shopping") })
    }

    @Test fun appPageUnderAFilterOffersMarkTheseSeenForTheRowsShown() {
        val scopes = ArrayList<CentreClearScope>()
        compose.setContent {
            RiyoTheme(dark = false) {
                val s = filterState
                val rows = com.riyo.app.domain.engine.CentreModel.notificationsOf(s.data, "com.whatsapp", null, CentreFilter.NEED_AWARENESS, now)
                CentreAppPageContent(s, "com.whatsapp", null, group(rows), CentreFilter.NEED_AWARENESS, {}, {}, {}, {}, { scopes += it })
            }
        }
        compose.onNodeWithText(CentreText.MARK_THESE_SEEN).performClick()
        confirmClear()
        assertEquals(listOf<CentreClearScope>(CentreClearScope.Ids(listOf(1L))), scopes)
    }

    // ------------------------------------------------------------------ rows, header and chips (fix wave 1)

    @Test fun appPageRowsLeadWithTheKindAndRepeatNoAppName() {
        val plain = note(7, "com.amazon", "Amazon", Category.SHOPPING, "SECRET-TITLE", "SECRET-BODY", null)
        compose.setContent {
            RiyoTheme(dark = false) {
                val s = state(listOf(CentreApp("com.amazon", "Amazon", 1, 1, 0, now, listOf(7), listOf(7))))
                CentreAppPageContent(s, "com.amazon", null, group(listOf(plain)), CentreFilter.ALL, {}, {}, {}, {}, {})
            }
        }
        assertEquals(1, compose.onAllNodes(hasText("Amazon")).fetchSemanticsNodes().size)
        assertTrue(shown().none { it.contains("Amazon ·") })
        compose.onNodeWithText("Notification").assertIsDisplayed()
        assertNoSecrets()
    }

    @Test fun searchRowsKeepTheAppAndKind() {
        compose.setContent { RiyoTheme(dark = false) { CentreSearchContent(state(), "x", {}, listOf(bank), {}, {}) } }
        compose.onNodeWithText("Revolut · Notification").assertIsDisplayed()
    }

    @Test fun headerDoorsAreOneRowAndChipsDoNotClipAtLargeFont() {
        var fontScale by mutableStateOf(1.0f)
        compose.setContent {
            RiyoTheme(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    CentreHomeContent(state(), 2, CentreFilter.ALL, {}, CentreTab.APPS, {}, {}, {}, {}, {}, {})
                }
            }
        }
        val tops = listOf("Open Search", "Open Dashboard", "Open Suggestions", "Open More").map { l ->
            compose.onNode(androidx.compose.ui.test.SemanticsMatcher("door $l") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == l }).fetchSemanticsNode().boundsInRoot.top
        }
        assertEquals("the doors share one row at normal size: $tops", 1, tops.map { it.toInt() }.toSet().size)
        compose.runOnUiThread { fontScale = 1.6f }
        compose.waitForIdle()
        val width = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot.width
        listOf(CentreText.NEED_AWARENESS, "New", "All").forEach { label ->
            val b = compose.onAllNodes(hasText(label)).onFirst().fetchSemanticsNode().boundsInRoot
            assertTrue("$label chip is whole on screen at 1.6: $b", b.left >= 0f && b.right <= width + 1f)
        }
    }
}
