package com.riyo.app.ui.dio.freeze.screens.apps

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.Routes
import com.riyo.app.ui.dio.DioRoutes
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.freeze.DioAppProvenance
import com.riyo.app.ui.screens.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DIO freeze wave 2, apps stream: apps as provenance. Counting parity with the shared model (DioAppProvenance over
 * DioWorld.situations), ordering by situations (never volume), the Active / Quiet filter and its wording when Riyo is not
 * observing, Busiest apps as supporting info only, settings rows that open existing routes only, and banned words.
 * Synthetic data only.
 */
class DioAppsModelTest {
    private var nextId = 90_000L
    private fun RiyoNotification.uniq() = copy(id = nextId++)

    private val amazon = "in.amazon.mShop.android.shopping"
    private val indigo = "in.goindigo.android"
    private val noisy = "com.synthetic.newsfeed"
    private fun amazon(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(amazon, "Amazon", title, text, minutesAgo)).uniq()
    private fun flight(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(indigo, "IndiGo", title, text, minutesAgo)).uniq()
    private fun dm(from: String, minutesAgo: Long, text: String, codes: Set<Reason> = emptySet()) =
        Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = Msg.WHATSAPP, sender = from).copy(reasonCodes = codes).uniq()
    private fun fraud(minutesAgo: Long) = Fixtures.note(level = PriorityLevel.CRITICAL, title = "Bank", text = "Suspicious transaction on card 4421",
        minutesAgo = minutesAgo, app = "SynBank", pkg = "com.synthetic.bank", event = Fixtures.event(EventType.SUSPICIOUS)).uniq()
    private fun news(n: Int) = (0 until n).map {
        Fixtures.note(level = PriorityLevel.LOW, space = Category.NEWS, minutesAgo = 30L + it, title = "Headline $it", text = "Story $it",
            app = "Newsfeed", pkg = noisy).uniq()
    }

    private fun source(all: List<RiyoNotification>, rules: List<Rule> = emptyList()) =
        DioSource(all, SpaceCatalog.EMPTY, now, rules, RiyoSettings(), emptyMap(), zone)

    private fun world(s: DioSource): DioWorld = DioWorldModel.of(s, now, zone, null, DioObservation(VisibilityState.OBSERVING, emptyList(), 1L))

    private fun mixed(): DioSource {
        val all = listOf(
            amazon("Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60),
            amazon("Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 30),
            amazon("Shipped", "Order #402-5559999-1111111 has been shipped", 26 * 60),
            amazon("Delivered", "Your package was delivered. Order #402-5559999-1111111", 15),
            flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60),
            flight("Gate changed", "6E 2134 now departs from gate 14", 20),
            fraud(10),
            dm("Asha", 5, "can you call me", setOf(Reason.REACH_OUT_ASK)),
            dm("Ravi", 40, "see you"),
        ) + news(25)
        return source(all, rules = listOf(Msg.prioritizePerson("Asha")))
    }

    // ------------------------------------------------------------------------------------------------ parity

    @Test fun provenanceCountsEqualTheModel() {
        val s = mixed()
        val w = world(s)
        assertTrue("fixture builds situations", w.situations.isNotEmpty())
        val apps = DioAppsModel.of(s, w)
        val provenance = DioAppProvenance.of(w.situations).associateBy { it.source }
        apps.forEach { a ->
            val p = provenance[a.label] ?: provenance[a.pkg]
            assertEquals("situations for ${a.label}", p?.situations ?: 0, a.item.situations)
            assertEquals("needs me for ${a.label}", p?.needsMe ?: 0, a.needsMe)
            assertEquals(a.item.situations, a.situations.size)
            assertEquals(a.item.situations, a.needsMe + a.happening + a.settled + a.unknown)
            assertEquals("the icon resolves from the package", a.pkg, a.item.source)
        }
        // Every situation is attributed to at least one listed app, and Needs me in total matches the model.
        w.situations.forEach { s1 -> assertTrue(s1.id, apps.any { a -> s1 in a.situations }) }
        assertEquals(w.situations.count { it.grammar == DioGrammar.NEEDS_ME },
            w.situations.count { s1 -> s1.grammar == DioGrammar.NEEDS_ME && apps.any { s1 in it.situations } })
        assertEquals(setOf(amazon, indigo, Msg.WHATSAPP, "com.synthetic.bank", noisy), apps.map { it.pkg }.toSet())
    }

    @Test fun dontCollectAppsAreNotListed() {
        val s = source(mixed().all, rules = listOf(Rule(scope = RuleScope.APP, action = RuleAction.EXCLUDE, packageName = noisy)))
        assertFalse(DioAppsModel.of(s, world(s)).any { it.pkg == noisy })
    }

    @Test fun emptyWorldListsNothing() {
        val s = source(emptyList())
        assertTrue(DioAppsModel.of(s, world(s)).isEmpty())
        assertTrue(DioAppsModel.busy(s, SpioPeriod.TODAY).isEmpty())
    }

    // ------------------------------------------------------------------------------------------------ ordering

    @Test fun primaryListIsOrderedBySituationsNotVolume() {
        val s = mixed()
        val apps = DioAppsModel.of(s, world(s))
        val feed = apps.first { it.pkg == noisy }
        assertTrue("the noisy feed sends the most", apps.all { it.kept <= feed.kept })
        assertTrue("precondition: the feed backs no live situation", !feed.active)
        // Busiest apps (supporting info) put the feed first; the primary list never does.
        assertEquals(noisy, DioAppsModel.busy(s, SpioPeriod.TODAY).first().pkg)
        assertNotEquals(noisy, apps.first().pkg)
        assertTrue("every active app comes before every app with nothing in progress",
            apps.indexOfLast { it.active } < apps.indexOfFirst { !it.active })
        assertEquals(apps, apps.sortedWith(DioAppsModel.ORDER))
        assertTrue("an app with Needs me leads", apps.first().needsMe > 0)
    }

    @Test fun orderComparatorIgnoresKeptCounts() {
        fun app(pkg: String, kept: Int, vararg g: DioGrammar) = DioAppInContext(
            pkg, pkg, DioAppProvenance.Item(pkg, g.size, g.count { it == DioGrammar.NEEDS_ME }),
            happening = g.count { it == DioGrammar.HAPPENING }, settled = g.count { it == DioGrammar.SETTLED }, unknown = g.count { it == DioGrammar.UNKNOWN },
            situations = g.mapIndexed { i, gr -> sit("$pkg:$i", gr, DioSituationType.OTHER, "x") }, areaIds = listOf("OTHER"), kept = kept)
        val loud = app("a.loud", 500)
        val settledOnly = app("b.settled", 2, DioGrammar.SETTLED)
        val happening = app("c.happening", 1, DioGrammar.HAPPENING)
        val needs = app("d.needs", 1, DioGrammar.NEEDS_ME)
        assertEquals(listOf(needs, happening, settledOnly, loud), listOf(loud, settledOnly, happening, needs).sortedWith(DioAppsModel.ORDER))
    }

    // ------------------------------------------------------------------------------------------------ filters + wording

    @Test fun activeAndQuietFilters() {
        val s = mixed()
        val apps = DioAppsModel.of(s, world(s))
        val active = DioAppsModel.filter(apps, DioAppsFilter.ACTIVE)
        val quiet = DioAppsModel.filter(apps, DioAppsFilter.QUIET)
        assertTrue(active.all { a -> a.situations.any { it.grammar == DioGrammar.NEEDS_ME || it.grammar == DioGrammar.HAPPENING } })
        assertTrue(quiet.none { a -> a.situations.any { it.grammar == DioGrammar.NEEDS_ME || it.grammar == DioGrammar.HAPPENING } })
        assertEquals(apps.toSet(), (active + quiet).toSet())
        assertEquals(apps.size, active.size + quiet.size)
        assertEquals(apps, DioAppsModel.filter(apps, DioAppsFilter.ALL))
    }

    @Test fun unknownOnlyAppIsNotActive() {
        val a = DioAppInContext("p", "P", DioAppProvenance.Item("p", 1, 0), 0, 0, 1,
            listOf(sit("u", DioGrammar.UNKNOWN, DioSituationType.OTHER, "Not sure yet")), listOf("OTHER"), 3)
        assertFalse(a.active)
        assertEquals(listOf(a), DioAppsModel.filter(listOf(a), DioAppsFilter.QUIET))
    }

    @Test fun quietIsNeverSaidForWhatRiyoCouldNotSee() {
        assertEquals("Quiet", DioAppsWords.filterLabel(DioAppsFilter.QUIET, observing = true))
        val unobserved = DioAppsWords.filterLabel(DioAppsFilter.QUIET, observing = false)
        assertEquals("Nothing in progress", unobserved)
        val idle = DioAppInContext("p", "P", DioAppProvenance.Item("p", 0, 0), 0, 0, 0, emptyList(), listOf("NEWS"), 0)
        assertEquals("Nothing in progress", DioAppsWords.context(idle, observing = true))
        assertEquals("Nothing in progress that Riyo saw", DioAppsWords.context(idle, observing = false))
        val notObserving = DioAppsFilter.entries.flatMap { f ->
            listOf(DioAppsWords.filterLabel(f, false), DioAppsWords.empty(f, false).first, DioAppsWords.empty(f, false).second.orEmpty())
        } + DioAppsWords.context(idle, false) + DioAppsWords.busyNone(SpioPeriod.TODAY, false) + DioAppsWords.detailNoSituations("P", false)
        notObserving.forEach { assertFalse(it, Regex("(?i)quiet").containsMatchIn(it)) }
    }

    @Test fun contextLinesComeFromTheModelsSituations() {
        val delivery = sit("e:1", DioGrammar.HAPPENING, DioSituationType.DELIVERY, "Out for delivery")
        val one = DioAppInContext("p", "Shop", DioAppProvenance.Item("p", 1, 0), 1, 0, 0, listOf(delivery), listOf("SHOPPING"), 2)
        assertEquals("1 order · Out for delivery", DioAppsWords.context(one, true))
        val chats = (1..3).map { sit("c:$it", if (it == 1) DioGrammar.NEEDS_ME else DioGrammar.HAPPENING, DioSituationType.CONVERSATION, "2 new messages") }
        val three = DioAppInContext("w", "Chat", DioAppProvenance.Item("w", 3, 1), 2, 0, 0, chats, listOf("PERSONAL"), 9)
        assertEquals("3 conversations", DioAppsWords.context(three, true))
        val settled = DioAppInContext("s", "S", DioAppProvenance.Item("s", 2, 0), 0, 2, 0,
            listOf(sit("x", DioGrammar.SETTLED, DioSituationType.RIDE, "Completed"), sit("y", DioGrammar.SETTLED, DioSituationType.RIDE, "Completed")), listOf("TRAVEL_DELIVERY"), 2)
        assertEquals("Nothing in progress · 2 settled", DioAppsWords.context(settled, true))
    }

    // ------------------------------------------------------------------------------------------------ settings

    @Test fun settingsRowsOpenOnlyExistingRoutes() {
        val rows = DioAppsSettings.rows
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        assertEquals(listOf("Include apps", "Areas & categories", "Attention preferences", "Privacy & data", "Notifications", "Theme", "Reset & support"),
            rows.map { it.title })
        rows.forEach { r ->
            assertTrue(r.route, r.route in DioAppsSettings.EXISTING)
            assertFalse("no new Dio screen: ${r.route}", r.route.startsWith("dio/w"))
        }
        // Each target is a registered destination: a Routes constant composed in RiyoApp.kt, a settings section, or Dio classic.
        val riyoApp = File("src/main/java/com/riyo/app/ui/RiyoApp.kt").readText()
        val dioGraph = File("src/main/java/com/riyo/app/ui/dio/DioNavGraph.kt").readText()
        val constants = Routes::class.java.declaredFields.filter { it.type == String::class.java }
            .associate { f -> f.isAccessible = true; f.name to f.get(null) as String }
        DioAppsSettings.EXISTING.forEach { route ->
            when {
                route == DioRoutes.CLASSIC -> assertTrue(dioGraph.contains("composable(DioRoutes.CLASSIC)"))
                route.startsWith("settings/") -> {
                    assertTrue(SettingsSection.entries.any { Routes.settings(it) == route })
                    assertTrue(riyoApp.contains("composable(Routes.SETTINGS_SECTION"))
                }
                else -> {
                    val name = constants.entries.firstOrNull { it.value == route }?.key
                    assertTrue("a Routes constant: $route", name != null)
                    assertTrue("registered: $name", riyoApp.contains("composable(Routes.$name)") || riyoApp.contains("composable(Routes.$name,"))
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ banned words

    private val banned = Regex("""(?i)(awaiting your reply|waiting on you|waiting for you|typing|online|\bscore|streak|\bAI\b|escalat|busier|quieter|""" +
        """needs you|awareness|\bETA\b|km away|minutes away|arriving in|too many|spam|noisy|screen time)""")

    @Test fun noBannedWordsAnywhere() {
        val s = mixed()
        val apps = DioAppsModel.of(s, world(s))
        val copy = buildList {
            addAll(listOf(DioAppsWords.TITLE, DioAppsWords.SUBTITLE, DioAppsWords.DETAIL_SUBTITLE, DioAppsWords.SETTINGS_TITLE,
                DioAppsWords.SETTINGS_SUBTITLE, DioAppsWords.BUSY_TITLE, DioAppsWords.BUSY_ALL, DioAppsWords.DETAIL_FIGURES,
                DioAppsWords.RULES_BODY, DioAppsWords.NOT_FOUND, DioAppsWords.NOT_FOUND_BODY))
            listOf(true, false).forEach { o ->
                DioAppsFilter.entries.forEach { f -> add(DioAppsWords.filterLabel(f, o)); add(DioAppsWords.empty(f, o).first); DioAppsWords.empty(f, o).second?.let(::add) }
                apps.forEach { add(DioAppsWords.context(it, o)) }
                add(DioAppsWords.detailNoSituations("App", o))
                SpioPeriod.entries.forEach { add(DioAppsWords.busyNone(it, o)) }
            }
            SpioPeriod.entries.forEach { add(DioAppsWords.busyCaption(it)); add(DioAppsWords.detailNone("App", it)) }
            add(DioAppsWords.keptIn("App", "Shopping")); add(DioAppsWords.rulesFor("App"))
            DioAppsSettings.rows.forEach { add(it.title); add(it.body) }
        }
        copy.forEach { assertFalse(it, banned.containsMatchIn(it)) }
        // "Quiet" appears only as the owner's chip label while Riyo is observing.
        assertEquals(listOf("Quiet"), copy.filter { Regex("(?i)quiet").containsMatchIn(it) }.distinct())
        // Never message text: context lines are built from the model's status lines and type nouns only.
        val texts = s.all.map { it.text }.filter { it.length > 8 }
        apps.forEach { a -> texts.forEach { t -> assertFalse(DioAppsWords.context(a, true).contains(t)) } }
    }

    private fun sit(id: String, g: DioGrammar, t: DioSituationType, status: String) = DioSituation(
        id = id, title = "T", type = t, areaId = "OTHER", state = "ACTIVE", grammar = g, statusLine = status, changeType = null,
        sources = listOf("p"), evidenceCount = 1, startedAt = now - 1000, updatedAt = now - id.hashCode().toLong().mod(1000L), expectedNext = null,
        expiresAt = null, confidence = if (g == DioGrammar.UNKNOWN) 0f else 1f, coverage = DioCoverage.COVERED, stages = emptyList(), actions = emptyList(),
    )
}
