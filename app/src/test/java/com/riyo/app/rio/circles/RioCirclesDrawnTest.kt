package com.riyo.app.rio.circles

import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.RioCircle
import com.riyo.app.ui.Nav
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.PeopleViewModel
import com.riyo.app.ui.Routes
import com.riyo.app.ui.people.CIRCLE_DELETE_ROW_TAG
import com.riyo.app.ui.people.CIRCLE_MOVE_ROW_TAG
import com.riyo.app.ui.people.CIRCLE_PICTURE_TAG
import com.riyo.app.ui.people.MAKE_CIRCLE_DRAWN_TAG
import com.riyo.app.ui.people.MOVE_CANCEL_DRAWN_TAG
import com.riyo.app.ui.people.MOVE_DONE_DRAWN_TAG
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.people.PersonCirclesSection
import com.riyo.app.ui.people.RioCircleCard
import com.riyo.app.ui.people.RioCircleEmptyCard
import com.riyo.app.ui.people.RioCircleMove
import com.riyo.app.ui.people.RioCircleScreen
import com.riyo.app.ui.people.RioCircleWords
import com.riyo.app.ui.people.RioCirclesScreen
import com.riyo.app.ui.people.circleChipTag
import com.riyo.app.ui.people.personRowTag
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.riyoColorsFor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import kotlin.math.abs

/**
 * The circles screens against R4.3's drawings (screens check of 29 Nov 2026, 2afe8f4a...; Master's fix list M-3 to M-10 and the
 * circles-only LOWs L-1, L-2, L-3, L-4, L-7, L-8, L-9). Each fix is pinned by what the screen lays out (bounds in dp, the text
 * style each Text is laid out with, or the pixels of a drawn ground), each with a negative control that shows the check can fail.
 * The drawn values come from the rendered R4.3 and R5 frames (1 CSS px read as 1 dp). Look 1 roles, light; made-up names only.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RioCirclesDrawnTest {
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            RioCircleMove.moving.value = null
            com.riyo.app.TestDbIo.awaitIdle()
            Thread.sleep(600)
        }
    }
    val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val light: RiyoColors = riyoColorsFor(RiyoLook.LOOK1, dark = false)

    // ------------------------------------------------------------------ helpers

    private val dp get() = compose.density.density
    private fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
    private fun nodes(unmerged: Boolean): List<SemanticsNode> = compose.onAllNodes(isRoot(), useUnmergedTree = unmerged).fetchSemanticsNodes().flatMap(::walk)
    private fun texts() = nodes(false).flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }
    private fun waitFor(timeout: Long = 20_000, ok: () -> Boolean) = compose.waitUntil(timeout) { compose.waitForIdle(); ok() }
    /** The one merged node that shows [words] and can be clicked (a button's tap area). */
    private fun tapNode(words: String): SemanticsNode = compose.onNode(hasText(words) and hasClickAction()).fetchSemanticsNode()
    /** The Text node (unmerged) that shows exactly [words]; [i]-th of them. */
    private fun textNode(words: String, i: Int = 0): SemanticsNode =
        nodes(true).filter { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == words } == true && n.config.contains(SemanticsActions.GetTextLayoutResult) }[i]
    private fun tagged(tag: String): SemanticsNode = compose.onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode()
    /** The style a Text node was laid out with (its size, weight and colour, as drawn). */
    private fun style(n: SemanticsNode): TextStyle {
        val out = mutableListOf<TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first().layoutInput.style
    }
    private fun Rect.dpW() = width / dp
    private fun Rect.dpH() = height / dp
    private fun near(what: String, want: Float, got: Float, tol: Float = 0.6f) = assertTrue("$what: want $want dp, got $got dp", abs(want - got) <= tol)
    private fun capture(): Bitmap {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        return Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(android.graphics.Canvas(it)) }
    }
    private fun px(b: Bitmap, xDp: Float, yDp: Float): Int = b.getPixel((xDp * dp).toInt(), (yDp * dp).toInt())
    private fun hex(v: Int) = "%08X".format(v)

    private val content = mutableStateOf<Pair<Int, @Composable () -> Unit>?>(null)
    private var hosted = false
    private var generation = 0
    private fun show(body: @Composable () -> Unit) {
        val next = (generation++) to body
        if (!hosted) {
            content.value = next; hosted = true
            compose.setContent { content.value?.let { (g, b) -> androidx.compose.runtime.key(g) { b() } } }
        } else compose.runOnIdle { content.value = next }
        compose.waitForIdle()
    }

    private class Seeded(val people: Map<String, Person>, val circles: Map<String, RioCircle>)

    private fun seed(names: List<String>, hidden: Set<String> = emptySet(), circles: Map<String, List<String>> = emptyMap(), places: Map<String, Int> = emptyMap()): Seeded {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        return runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.settings.setHideNames(false); c.profile.save("Test", LocalDate.of(1990, 1, 1))
            val now = System.currentTimeMillis()
            val ps = names.associateWith { n -> c.people.addPerson(Person(name = n), now).let { id -> c.people.people().single { it.id == id } } }
            hidden.forEach { c.people.setHidden(ps.getValue(it).id, true, now) }
            circles.forEach { (name, members) ->
                assertTrue(c.relationships.makeCircle(name))
                val uid = c.relationships.observeCircles().first().single { it.name == name }.uid
                members.forEach { assertTrue(c.relationships.addToCircle(uid, ps.getValue(it).uid)) }
                places[name]?.let { assertTrue(c.relationships.moveCircle(uid, it)) }
            }
            Seeded(c.people.people().associateBy { it.name }, c.relationships.observeCircles().first().associateBy { it.name })
        }
    }

    private lateinit var controller: NavHostController

    /** The circles routes in Look 1 roles, light. */
    private fun start(at: String) {
        show {
            RiyoTheme(dark = false, look = RiyoLook.LOOK1) {
                val ctl = rememberNavController()
                controller = ctl
                val nav = remember(ctl) { Nav(ctl) }
                NavHost(ctl, startDestination = Routes.RIO) {
                    composable(Routes.RIO) { PeopleScreen(nav, asTab = true) }
                    composable(Routes.RIO_CIRCLES) { RioCirclesScreen(nav) }
                    composable(Routes.RIO_CIRCLE, arguments = listOf(navArgument("circleUid") { type = NavType.StringType })) { e ->
                        RioCircleScreen(nav, e.arguments?.getString("circleUid").orEmpty())
                    }
                }
            }
        }
        if (at != Routes.RIO) compose.runOnIdle { controller.navigate(at) }
        waitFor { texts().isNotEmpty() }
    }

    private fun src(p: String) = File("src/main/java/com/riyo/app", p).readText().replace("\r\n", "\n")
    /** The code of a file with comments taken out (so a comment can never satisfy a scan). */
    private fun code(s: String) = s.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").lines().joinToString("\n") { it.substringBefore("//") }

    // ------------------------------------------------------------------ M-3 (RIO-06's two halves)

    @Test fun m3_addOrRemoveAndRename_equalHalvesAcrossTheRow_inside16_10Apart_15Bold_48TapAreas() {
        val s = seed(listOf("Bela", "Cato"), circles = mapOf("Family" to listOf("Bela")))
        start(Routes.rioCircle(s.circles.getValue("Family").uid))
        waitFor { texts().contains(RioCircleWords.RENAME) }
        val width = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot.width / dp
        val a = tapNode(RioCircleWords.ADD_OR_REMOVE).boundsInRoot; val r = tapNode(RioCircleWords.RENAME).boundsInRoot
        near("equal halves", a.dpW(), r.dpW())
        near("left edge inside 16", 16f, a.left / dp); near("right edge inside 16", width - 16f, r.right / dp); near("10 apart", 10f, (r.left - a.right) / dp)
        near("the tap area round the 44 drawn button", 48f, a.dpH()); near("the tap area round the 44 drawn button", 48f, r.dpH())
        listOf(RioCircleWords.ADD_OR_REMOVE, RioCircleWords.RENAME).forEach { w ->
            val st = style(textNode(w)); assertEquals("$w at 15", 15f, st.fontSize.value, 0.01f); assertEquals("$w at weight 700", FontWeight.Bold, st.fontWeight)
        }
        // Negative control: while nobody is listed, Rename alone fills the row (one flex child), so a fixed or wrap-content width fails.
        runBlocking { app.container.people.people().forEach { app.container.people.setHidden(it.id, true, System.currentTimeMillis()) } }
        waitFor { !texts().contains(RioCircleWords.ADD_OR_REMOVE) }
        near("Rename alone fills the row", width - 32f, tapNode(RioCircleWords.RENAME).boundsInRoot.dpW())
    }

    // ------------------------------------------------------------------ M-4, M-5, L-7 (RIO-06's Move tile)

    @Test fun m4_m5_l7_theMoveTile_theCirclesGlyphAt20_andEveryPlaceTaken_mutedTile_moveInSecondText_noChevron() {
        val s = seed(listOf("Bela"), circles = mapOf("Family" to listOf("Bela")))
        start(Routes.rioCircle(s.circles.getValue("Family").uid))
        waitFor { texts().contains(RioCircleWords.MOVE_LINE) }
        fun tileGround(): Int { val row = tagged(CIRCLE_MOVE_ROW_TAG).boundsInWindow; return px(capture(), row.left / dp + 16f + 3f, row.center.y / dp) }
        fun tileColours(): Set<Int> {
            val row = tagged(CIRCLE_MOVE_ROW_TAG).boundsInWindow; val b = capture(); val out = HashSet<Int>()
            val x0 = row.left / dp + 16f; val y0 = row.center.y / dp - 20f
            for (y in 0 until (40 * dp).toInt()) for (x in 0 until (40 * dp).toInt()) out += b.getPixel((x0 * dp).toInt() + x, (y0 * dp).toInt() + y)
            return out
        }
        // Available: the accent tile, the glyph in brand (primary), "Move" in main text.
        assertEquals("the accent tile", hex(light.aquaContainer.toArgb()), hex(tileGround()))
        assertTrue("the glyph is drawn in primary", light.primary.toArgb() in tileColours())
        assertEquals(light.textPrimary, style(textNode(RioCircleWords.MOVE)).color)
        // Every place taken (M-5): the muted tile, a main-text glyph, "Move" in second text, no chevron, and Move does nothing.
        runBlocking { listOf("A1", "A2", "A3", "A4", "A5").forEach { assertTrue(app.container.relationships.makeCircle(it)) } }
        waitFor { texts().contains(RioCircleWords.NOT_AVAILABLE) }
        assertEquals("the muted (sandContainer) tile", hex(light.sandContainer.toArgb()), hex(tileGround()))
        assertTrue("the glyph in main text", light.textPrimary.toArgb() in tileColours())
        assertFalse("negative control: no brand glyph now", light.primary.toArgb() in tileColours())
        assertEquals("Move in second text", light.textSecondary, style(textNode(RioCircleWords.MOVE)).color)
        // M-4 and L-7 in the code: R4.3's circles glyph at 20, never the folder-and-arrow glyph.
        val move = code(src("ui/people/RioCircles.kt")).substringAfter("val canMove = RioCircleLayout.canMove(ui.circles)").substringBefore("Delete")
        assertTrue(move.contains("CircleStrokeGlyph(CircleGlyphs.CIRCLES, if (canMove) c.primary else c.textPrimary, Modifier.size(20.dp))"))
        assertFalse("no RiyoGlyphs.Move anywhere in the circles screens", code(src("ui/people/RioCircles.kt")).contains("RiyoGlyphs.Move"))
        assertEquals("negative control (fails on 7aa1b6e6, whose tile drew Icon(RiyoGlyphs.Move.vector, ...)): every Icon in the Move block is the chevron",
            Regex("""Icon\(RiyoGlyphs\.ChevronRight""").findAll(move).toList().size, Regex("""Icon\(""").findAll(move).toList().size)
    }

    // ------------------------------------------------------------------ M-6 (the picker and "Circles for {name}")

    @Test fun m6_thePickerAndCirclesFor_tokenOrTile_thenTheName15Bold_thenTheTick_title20ExtraBold_done52() {
        val s = seed(listOf("Bela", "Cato"), circles = mapOf("Family" to listOf("Bela"), "Aunts" to emptyList()))
        start(Routes.rioCircle(s.circles.getValue("Family").uid))
        waitFor { texts().contains(RioCircleWords.RENAME) }
        compose.onNode(hasText(RioCircleWords.ADD_OR_REMOVE) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        waitFor { texts().contains(RioCircleWords.PICKER_LINE) }
        val title = style(textNode(RioCircleWords.whoIsIn("Family")))
        assertEquals(20f, title.fontSize.value, 0.01f); assertEquals(26f, title.lineHeight.value, 0.01f); assertEquals(FontWeight.ExtraBold, title.fontWeight)
        fun checkRows(lead: Float, rowHeight: Float, names: List<String>) {
            val rows = nodes(false).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox }
            assertEquals("one checkbox row per name", names, rows.map { r -> r.config.getOrNull(SemanticsProperties.Text)!!.map { it.text }.last() })
            rows.forEach { r ->
                val name = r.config.getOrNull(SemanticsProperties.Text)!!.last().text
                val nameNode = textNode(name, nodes(true).filter { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true &&
                    n.config.contains(SemanticsActions.GetTextLayoutResult) }.indexOfFirst { it.boundsInRoot.overlaps(r.boundsInRoot) })
                near("$name: the name starts after 16 + the lead + 12", 16f + lead + 12f, (nameNode.boundsInRoot.left - r.boundsInRoot.left) / dp)
                near("$name: the row", rowHeight, r.boundsInRoot.dpH())
                assertTrue("$name: negative control (fails on 7aa1b6e6): not the old 56-tall Material checkbox row", abs(r.boundsInRoot.dpH() - 56f) > 2f)
                // The tick is on the right: the name's box ends 12 + 24 + 16 before the row's end.
                near("$name: the tick on the right", 12f + 24f + 16f, (r.boundsInRoot.right - nameNode.boundsInRoot.right) / dp)
                val st = style(nameNode); assertEquals(15f, st.fontSize.value, 0.01f); assertEquals(FontWeight.Bold, st.fontWeight)
            }
        }
        checkRows(lead = 36f, rowHeight = 60f, names = listOf("Bela", "Cato"))
        val done = tapNode(RioCircleWords.DONE).boundsInRoot
        near("Done is drawn 52", 52f, done.dpH())
        val dst = style(textNode(RioCircleWords.DONE)); assertEquals(16f, dst.fontSize.value, 0.01f); assertEquals(FontWeight.Bold, dst.fontWeight)
        assertEquals("Done's words on the brand ground", light.onPrimary, dst.color)
        // R-2: Done 8 below the last row, as drawn (`.list.mt8` foot 6394 to `.btn` 6402).
        val lastRow = nodes(false).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox }.maxOf { it.boundsInRoot.bottom }
        near("Done 8 below the last row", 8f, (done.top - lastRow) / dp)
        assertTrue("negative control (fails on 9a234265's 16): not 16 below", abs((done.top - lastRow) / dp - 16f) > 3f)
        // "Circles for {name}": the accent circle tile (40) leads each row.
        val vm = PeopleViewModel(app.container, readsContacts = false)
        show {
            RiyoTheme(dark = false, look = RiyoLook.LOOK1) {
                val ui by vm.ui.collectAsStateWithLifecycle()
                Column { ui.people.firstOrNull { it.name == "Bela" }?.let { p -> PersonCirclesSection(p, ui, vm, onOpenCircle = { }, onFailed = { }) } }
            }
        }
        waitFor { texts().contains(RioCircleWords.ADD_TO_A_CIRCLE) }
        compose.onNode(hasText(RioCircleWords.ADD_TO_A_CIRCLE) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        waitFor { texts().contains(RioCircleWords.circlesFor("Bela")) }
        checkRows(lead = 40f, rowHeight = 64f, names = listOf("Aunts", "Family"))
    }

    // ------------------------------------------------------------------ M-7 (move mode's Cancel and Done)

    @Test fun m7_moveMode_cancelAndDone_equalHalvesAcrossTheCard_still44Tall() {
        val bela = Person(id = 1, name = "Bela", uid = "p-bela")
        val circles = listOf(RioCircle("uid-a", "Family", null, setOf(bela.uid)), RioCircle("uid-b", "Friends", null, emptySet()))
        val ui = PeopleUi(loaded = true, people = listOf(bela), circles = circles)
        show { RiyoTheme(dark = false, look = RiyoLook.LOOK1) { Column { RioCircleCard(false, circles, ui::shownMembers, circles[0], null, { }, { }, { }, { }, { }) } } }
        val cancel = tagged(MOVE_CANCEL_DRAWN_TAG).boundsInRoot; val done = tagged(MOVE_DONE_DRAWN_TAG).boundsInRoot
        val card = tagged(CIRCLE_PICTURE_TAG).boundsInRoot
        near("equal halves", cancel.dpW(), done.dpW())
        near("across the card inside 14, 10 apart", (card.dpW() - 28f - 10f) / 2f, cancel.dpW())
        near("Cancel starts 14 in", 14f, (cancel.left - card.left) / dp); near("Done ends 14 in", 14f, (card.right - done.right) / dp)
        near(44f.toString(), 44f, cancel.dpH()); near(44f.toString(), 44f, done.dpH())
        // Negative control: RIO-01-NC's "Make a circle" (one button, not a pair) keeps its drawn width.
        show { RiyoTheme(dark = false, look = RiyoLook.LOOK1) { Column { RioCircleEmptyCard(false, onMakeCircle = { }) } } }
        assertTrue("RIO-01-NC's button stays compact", tagged(MAKE_CIRCLE_DRAWN_TAG).boundsInRoot.dpW() < 220f)
    }

    // ------------------------------------------------------------------ M-8, L-4 (RIO-03's Circles part)

    @Test fun m8_l4_thePersonPagesCirclesCard_16AllRound_theLinkOnItsOwnLineAtTheChipsFoot_chips14SemiBoldOnTheMutedGround() {
        val s = seed(listOf("Bela"), circles = mapOf("Family" to listOf("Bela")))
        val vm = PeopleViewModel(app.container, readsContacts = false)
        show {
            RiyoTheme(dark = false, look = RiyoLook.LOOK1) {
                val ui by vm.ui.collectAsStateWithLifecycle()
                Column { ui.people.firstOrNull { it.name == "Bela" }?.let { p -> PersonCirclesSection(p, ui, vm, onOpenCircle = { }, onFailed = { }) } }
            }
        }
        waitFor { texts().contains(RioCircleWords.ADD_TO_A_CIRCLE) }
        val heading = textNode(RioCircleWords.CIRCLES).boundsInRoot
        val chip = tagged(circleChipTag(s.circles.getValue("Family").uid)).boundsInRoot
        val link = tapNode(RioCircleWords.ADD_TO_A_CIRCLE).boundsInRoot
        val cardTop = heading.bottom / dp + 8f
        // R-1: R4.3's 16 is to the drawn 36 chip, which sits 6 inside its 48 tap area.
        val drawnChipTop = chip.center.y / dp - 18f
        near("the drawn chip 16 below the card's top", 16f, drawnChipTop - cardTop)
        near("its tap area stays 48, 6 above the drawn chip", 48f, chip.dpH()); near("the tap area 10 below the card's top", 10f, chip.top / dp - cardTop)
        assertTrue("negative control (fails on 9a234265, which drew the chip 22 down): not 22", abs(drawnChipTop - cardTop - 22f) > 3f)
        near("the chips start 16 in", 16f, chip.left / dp); near("the link starts 16 in", 16f, link.left / dp)
        near("the link sits at the chips' foot, on its own line (as R4.3 renders it)", chip.bottom / dp, link.top / dp)
        assertTrue("negative control: the link is not on the chips' line", link.top >= chip.bottom - 0.5f)
        val st = style(textNode("Family")); assertEquals(14f, st.fontSize.value, 0.01f); assertEquals(FontWeight.SemiBold, st.fontWeight)
        val b = capture(); val w = chip.left / dp + 4f; val y = chip.center.y / dp
        assertEquals("the chip's muted ground (sandContainer)", hex(light.sandContainer.toArgb()), hex(px(b, w, y)))
        assertFalse("negative control: not the old surfaceMuted", hex(light.surfaceMuted.toArgb()) == hex(px(b, w, y)))
        // R-1 in pixels: the drawn chip's top edge is at the card's top + 16 (2 inside it: the chip ground; 2 above it: the card).
        val mid = chip.center.x / dp
        assertEquals("2 inside the drawn chip's top", hex(light.sandContainer.toArgb()), hex(px(b, mid, cardTop + 16f + 2f)))
        assertEquals("2 above the drawn chip's top: the card", hex(light.surface.toArgb()), hex(px(b, mid, cardTop + 16f - 2f)))
        // The card's height: R-1's padding gives 10 + 48 (the chip's tap area) + 48 (the link's) + 14 = 120 (128 at 9a234265). That
        // is the drawn 16 + 36 + 44 + 16 = 112 plus the 8 where the two 48 tap areas meet (6 below the drawn chip, 2 above the drawn
        // link), the same kept departure as the chip rows. The run of card-ground pixels down its right side, inside its 1 edge (118).
        val xRight = chip.left / dp + (compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot.width / dp - 32f) - 4f
        var yy = cardTop + 4f; while (hex(px(b, xRight, yy)) == hex(light.surface.toArgb()) && yy > cardTop - 10f) yy -= 0.25f
        val top = yy; yy = cardTop + 4f
        while (hex(px(b, xRight, yy)) == hex(light.surface.toArgb()) && yy < cardTop + 200f) yy += 0.25f
        near("the card's ground inside its edge (120 less the two 1 edges)", 118f, yy - top, tol = 1.5f)
        assertTrue("negative control (fails on 9a234265's 128-tall card)", abs((yy - top) - 126f) > 3f)
    }

    // ------------------------------------------------------------------ M-9 (the delete confirmation)

    @Test fun m9_theDeleteConfirmation_deleteInTheErrorColour_keepIsNot() {
        val s = seed(listOf("Bela"), circles = mapOf("Family" to listOf("Bela")))
        start(Routes.rioCircle(s.circles.getValue("Family").uid))
        waitFor { texts().contains(RioCircleWords.RENAME) }
        compose.onNode(hasTestTag(CIRCLE_DELETE_ROW_TAG)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { texts().contains(RioCircleWords.deleteTitle("Family")) }
        assertEquals("Delete in error", light.error, style(textNode(RioCircleWords.DELETE)).color)
        assertTrue("negative control: Keep is not in error", style(textNode(RioCircleWords.KEEP)).color != light.error)
    }

    // ------------------------------------------------------------------ M-10 (RIO-05's "Make a circle")

    @Test fun m10_theCirclesList_makeACircle_fullWidthInside16_52Tall_16Bold_aPlusAt20() {
        seed(listOf("Bela"), circles = mapOf("Family" to listOf("Bela")))
        start(Routes.RIO_CIRCLES)
        waitFor { texts().contains(RioCircleWords.LIST_FOOT) }
        val width = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot.width / dp
        compose.onNode(hasText(RioCircleWords.MAKE_A_CIRCLE) and hasClickAction()).performScrollTo()
        val b = tapNode(RioCircleWords.MAKE_A_CIRCLE).boundsInRoot
        near("52 tall as drawn", 52f, b.dpH()); near("full width inside 16", width - 32f, b.dpW()); near("16 in", 16f, b.left / dp)
        val st = style(textNode(RioCircleWords.MAKE_A_CIRCLE)); assertEquals(16f, st.fontSize.value, 0.01f); assertEquals(FontWeight.Bold, st.fontWeight)
        assertTrue("the plus at 20", code(src("ui/people/RioCircles.kt")).contains("CircleStrokeGlyph(CircleGlyphs.PLUS, ink, Modifier.size(if (large) 20.dp else 18.dp))"))
        assertTrue("RIO-05 asks for the large button", code(src("ui/people/RioCircles.kt")).contains("plus = true, large = true)"))
    }

    // ------------------------------------------------------------------ L-1 (insets and gaps on RIO-06)

    @Test fun l1_headingsAndCaptions_inLineWithTheCardsAt16_10ToTheCard_14ToTheButtons() {
        val s = seed(listOf("Bela", "Cato"), circles = mapOf("Family" to listOf("Bela", "Cato")))
        start(Routes.rioCircle(s.circles.getValue("Family").uid))
        waitFor { texts().contains(RioCircleWords.LISTED_A_TO_Z) }
        val heading = textNode(RioCircleWords.peopleIn("Family")).boundsInRoot
        val firstRow = tagged(personRowTag(s.people.getValue("Bela").id)).boundsInRoot
        val caption = textNode(RioCircleWords.LISTED_A_TO_Z).boundsInRoot
        val buttons = tapNode(RioCircleWords.RENAME).boundsInRoot
        near("the heading at 16", 16f, heading.left / dp); near("the card at 16", 16f, firstRow.left / dp); near("the caption at 16", 16f, caption.left / dp)
        near("10 from the heading to the card", 10f, (firstRow.top - heading.bottom) / dp)
        // The drawn button is 44 inside the 48 tap area, so 14 to the drawn button is 12 to the tap area.
        near("14 from the caption to the drawn buttons", 12f, (buttons.top - caption.bottom) / dp)
        // R-3: the Move card 16 below the drawn buttons (their 44 sits 2 inside the 48 tap area).
        val move = tagged(CIRCLE_MOVE_ROW_TAG).boundsInRoot
        near("the Move card 16 below the drawn buttons", 16f, (move.top - buttons.bottom) / dp + 2f)
        assertTrue("negative control (fails on 9a234265's 18): not 18", abs((move.top - buttons.bottom) / dp + 2f - 18f) > 1f)
    }

    // ------------------------------------------------------------------ L-2, L-3, L-9 (in the code)

    @Test fun l2_l3_l9_rowNames16_lookOnesCardElevation_andNoDropShadowUnderTheMovingRing() {
        val c = code(src("ui/people/RioCircles.kt"))
        assertTrue("L-2: R4.3 `.rt>b` 16/22 at weight 700", c.contains("MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)"))
        assertEquals("L-2: the Q9 row, circle rows and member rows use it", 3, Regex("""style = rowName\(\)""").findAll(c).toList().size)
        assertTrue("L-2: the member initial at 16", c.contains("Text(p.initial, style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp)"))
        val helper = c.substringAfter("private fun Modifier.circleCard(").substringBefore("\n}\n")
        assertTrue("L-3: RiyoCard's elevation (floating in light, none in dark)", helper.contains("shadow(if (c.isDark) RiyoElevation.none else RiyoElevation.floating, shape,"))
        assertTrue("L-3: the edge", helper.contains("border(1.dp, c.divider, shape)"))
        assertEquals("L-3: the Q9 row, the circle rows, RIO-06's members and Move, and RIO-03's card", 5, Regex("""\.circleCard\(c, RoundedCornerShape\(20\.dp\)\)""").findAll(c).toList().size)
        val dzone = c.substringAfter("R4.3 `.dzone`").substringBefore("SnackbarHost")
        assertFalse("negative control: the delete zone stays without a shadow, as drawn", dzone.contains("circleCard"))
        val p = code(src("ui/people/RioCirclePicture.kt"))
        assertTrue("L-9: R5 `.cm.moving .cd`: the ring replaces the shadow", p.contains(".cssShadows(if (ringed) emptyList() else t.markShadows, MARK / 2, t.card)"))
        assertFalse("negative control: the old always-shadowed mark is gone", p.contains(".cssShadows(t.markShadows, MARK / 2, t.card)"))
    }

    // ------------------------------------------------------------------ L-8 (the card on RIO Home)

    /**
     * RIO Home's list spaces its items 16 apart (PeopleScreen's LazyColumn, Arrangement.spacedBy(RiyoSpacing.m), the app's 20 gutter).
     * In the same arrangement the card sits 10 below the item above it, as R5 draws it under the page head, and the item below it
     * still follows its foot by 16. Negative control: the more-than-six list (not the card) keeps the list's 16.
     */
    @Test fun l8_theCardSits10BelowTheItemAbove_andTheNextItemStill16BelowIt() {
        val bela = Person(id = 1, name = "Bela", uid = "p-bela")
        val circles = listOf(RioCircle("uid-a", "Family", null, setOf(bela.uid)))
        val ui = PeopleUi(loaded = true, people = listOf(bela), circles = circles)
        show {
            RiyoTheme(dark = false, look = RiyoLook.LOOK1) {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.fillMaxWidth().height(40.dp).testTag("above"))
                    RioCircleCard(false, circles, ui::shownMembers, null, null, { }, { }, { }, { }, { })
                    Box(Modifier.fillMaxWidth().height(40.dp).testTag("below"))
                }
            }
        }
        val above = tagged("above").boundsInRoot; val below = tagged("below").boundsInRoot
        val card = tagged(CIRCLE_PICTURE_TAG).boundsInRoot
        near("10 from the item above to the card, as R5", 10f, (card.top - above.bottom) / dp)
        val captionFoot = textNode(RioCircleWords.PLACED_A_TO_Z).boundsInRoot.bottom
        assertTrue("the item below follows the card's foot by 16 (the card's foot is below its caption)", (below.top - captionFoot) / dp >= 16f)
        show {
            RiyoTheme(dark = false, look = RiyoLook.LOOK1) {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.fillMaxWidth().height(40.dp).testTag("above"))
                    com.riyo.app.ui.people.RioCirclesOverflowList(ui.copy(circles = (1..7).map { RioCircle("u$it", "Circle ${'A' + it}", null, emptySet()) })) { }
                }
            }
        }
        val heading = textNode(RioCircleWords.YOUR_CIRCLES).boundsInRoot
        assertTrue("negative control: other items keep the list's 16 (and more)", (heading.top - tagged("above").boundsInRoot.bottom) / dp >= 16f)
    }
}
