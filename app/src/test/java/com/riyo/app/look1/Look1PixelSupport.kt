package com.riyo.app.look1

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate

/*
 * Look 1 test support (plan R3, N3 to N8). It names no Look 1 symbol, so the same code recorded the base values at 180a4dcd
 * before any Look 1 edit (plan R8) and checks them after. Capture: the window's decor view drawn into a bitmap under
 * Robolectric's native graphics (ui/ScreenshotTest.kt:44-50); captureToImage times out here (base run 00a). Every sample point
 * is located from a named node's bounds in the window (re-check L-2), never at fixed screen coordinates.
 */

internal typealias Look1Rule = AndroidComposeTestRule<*, *>

internal object Look1Seed {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    /** As LiveHomeSceneTest.kt:163-170, plus three moments for Rio (synthetic words, dates relative to today). */
    fun seed() {
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true, System.currentTimeMillis())
        runBlocking {
            app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", LocalDate.of(1990, 1, 1))
            app.container.repository.loadDemoData()
            kotlinx.coroutines.withTimeout(30_000) { app.container.settings.settings.first { it.processingEnabled } }
            val today = LocalDate.now()
            fun say(s: String) = com.riyo.app.domain.people.MomentParser.parse(s, today) as com.riyo.app.domain.people.MomentParser.Parsed
            fun d(n: Long) = today.plusDays(n).let { "${it.dayOfMonth} ${it.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}" }
            app.container.people.remember(say("Rahul's birthday ${d(9)}"))
            app.container.people.remember(say("our anniversary ${d(31)} 2014"))
            app.container.people.remember(say("Nani's barsi ${d(75)}"))
        }
    }

    /** The first stored item's id, read from the seeded data (never a guessed literal). */
    fun firstNotificationId(): Long = runBlocking { app.container.repository.allRowIds().first() }
    /** A thread id the seeded data forms, read the way the app reads it (ThreadViewModel: ThreadResolver.threadId). */
    fun firstThreadId(): String = runBlocking { com.riyo.app.domain.engine.ThreadResolver.threadId(app.container.repository.observeAll().first().first()) }
    fun firstPersonId(): Long = runBlocking { app.container.people.observePeople().first().first().id }
}

internal object Look1Pixels {
    /** The window's decor view, drawn now (the canary in each test proves it is not blank). */
    /**
     * A frame that has stopped changing: captured again after 500 ms more of the test clock until two captures are the same, so
     * a page is never sampled while a part of it is still fading in (semantics nodes exist at alpha 0). At most 20 tries.
     */
    fun stableCapture(rule: Look1Rule): Bitmap {
        var a = capture(rule)
        repeat(20) {
            rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
            val b = capture(rule)
            if (a.sameAs(b)) return b
            a = b
        }
        error("the page did not settle in 10 s of the test clock")
    }

    fun capture(rule: Look1Rule): Bitmap {
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    fun argb(v: Int) = "%08X".format(v)

    /** Every pixel of [r] (window pixels), row by row, as SHA-256. */
    fun regionHash(b: Bitmap, r: Rect): String {
        val md = MessageDigest.getInstance("SHA-256")
        val x0 = r.left.toInt().coerceIn(0, b.width); val x1 = r.right.toInt().coerceIn(0, b.width)
        val y0 = r.top.toInt().coerceIn(0, b.height); val y1 = r.bottom.toInt().coerceIn(0, b.height)
        md.update("${x1 - x0}x${y1 - y0}".toByteArray())
        for (y in y0 until y1) for (x in x0 until x1) { val p = b.getPixel(x, y); md.update(byteArrayOf((p ushr 24).toByte(), (p ushr 16).toByte(), (p ushr 8).toByte(), p.toByte())) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Every distinct colour in [r]. */
    fun colours(b: Bitmap, r: Rect): Set<Int> {
        val out = HashSet<Int>()
        for (y in r.top.toInt().coerceIn(0, b.height) until r.bottom.toInt().coerceIn(0, b.height))
            for (x in r.left.toInt().coerceIn(0, b.width) until r.right.toInt().coerceIn(0, b.width)) out += b.getPixel(x, y)
        return out
    }

    /**
     * Text pixels: the region holds the [ink] colour exactly (fully covered stroke pixels), and every pixel lies between the
     * [ground] and the [ink], channel by channel (antialiasing blends the two), with 1 of rounding.
     */
    fun textCheck(b: Bitmap, r: Rect, ground: Int, ink: Int): String? {
        val cs = colours(b, r)
        if (ink !in cs) return "no pixel is exactly the ink ${argb(ink)} (colours ${cs.take(12).map { argb(it) }})"
        for (p in cs) for (s in intArrayOf(16, 8, 0)) {
            val v = (p shr s) and 255; val g = (ground shr s) and 255; val k = (ink shr s) and 255
            if (v < minOf(g, k) - 1 || v > maxOf(g, k) + 1) return "pixel ${argb(p)} is not between ground ${argb(ground)} and ink ${argb(ink)}"
        }
        return null
    }
}

/** A node on the page, found by its words (or tag, or spoken label), in the unmerged tree. */
internal class Look1Node(val words: String? = null, val tag: String? = null, val spoken: String? = null, val substring: Boolean = false) {
    fun matcher(): SemanticsMatcher = when {
        words != null -> hasText(words, substring = substring)
        tag != null -> hasTestTag(tag)
        else -> hasContentDescription(spoken!!, substring = substring)
    }
    fun find(rule: Look1Rule): SemanticsNode? = rule.onAllNodes(matcher(), useUnmergedTree = true).fetchSemanticsNodes()
        .firstOrNull { it.boundsInWindow.width > 0f && it.boundsInWindow.height > 0f }
    fun shown(rule: Look1Rule) = find(rule) != null
    override fun toString() = words ?: tag ?: "cd:$spoken"
}

/** How a sample point is placed against its node's window bounds (dp at the test's xxhdpi, 3 px per dp). */
internal enum class Look1Place {
    /** 8 dp to the left of the node, at its vertical centre (the gutter beside a title or a card's text). */
    LEFT_OF,
    /** 8 dp to the right of the node, at its vertical centre. */
    RIGHT_OF,
    /** Inside the node, 8 dp from its right edge, at its vertical centre. */
    INSIDE_RIGHT,
    /** Inside the node, 8 dp from its top-left corner. */
    INSIDE_TOP_LEFT,
}

internal fun Look1Place.at(r: Rect, dp: Float): Pair<Int, Int> {
    val e = 8 * dp
    val cy = ((r.top + r.bottom) / 2).toInt()
    return when (this) {
        Look1Place.LEFT_OF -> (r.left - e).toInt() to cy
        Look1Place.RIGHT_OF -> (r.right + e).toInt() to cy
        Look1Place.INSIDE_RIGHT -> (r.right - e).toInt() to cy
        Look1Place.INSIDE_TOP_LEFT -> (r.left + e).toInt() to (r.top + e).toInt()
    }
}

internal class Look1Sample(val node: Look1Node, val place: Look1Place)

/**
 * One sampled page. [open]: a tab slot (0 to 6) or a route. [known]: the clock-free node the recipe waits for, whose words are
 * asserted before sampling; it is also the named line whose pixels are recorded. [ground] and [card]: flat sample points.
 */
internal class Look1Page(
    val name: String,
    val slot: Int? = null,
    val route: (() -> String)? = null,
    val known: Look1Node,
    val ground: Look1Sample? = null,
    val card: Look1Sample? = null,
    val cardNode: Look1Node? = null,
    /** The recorded key of [cardNode]'s base bounds. */
    val cardNodeKey: String = "cardNode",
)

internal object Look1Pages {
    private fun n(w: String) = Look1Node(words = w)

    /** Frozen pages (plan N6 "Frozen pages"), off the scene, without the forced device flag. */
    val frozen = listOf(
        Look1Page("dio", slot = 0, known = n("Your digital world, at a glance."), ground = Look1Sample(n("Your digital world, at a glance."), Look1Place.LEFT_OF)),
        Look1Page("fio", slot = 1, known = n("How your attention moved today."), ground = Look1Sample(n("How your attention moved today."), Look1Place.LEFT_OF),
            card = Look1Sample(n("Step 5 of 5"), Look1Place.LEFT_OF)),
        Look1Page("home", slot = 3, known = n("The most important first."), ground = Look1Sample(Look1Node(spoken = "Riyo Centre", substring = true), Look1Place.LEFT_OF),
            card = Look1Sample(n("The most important first."), Look1Place.LEFT_OF)),
        Look1Page("tio", slot = 6, known = n("Grow your Tio")),
        Look1Page("history", route = { com.riyo.app.ui.Routes.HISTORY }, known = n("History"), ground = Look1Sample(n("History"), Look1Place.LEFT_OF),
            card = Look1Sample(n("Search history"), Look1Place.LEFT_OF)),
        Look1Page("notification", route = { com.riyo.app.ui.Routes.notification(Look1Seed.firstNotificationId()) }, known = Look1Node(spoken = "Mark important"),
            ground = Look1Sample(Look1Node(spoken = "Mark important"), Look1Place.LEFT_OF)),
        Look1Page("thread", route = { com.riyo.app.ui.Routes.thread(Look1Seed.firstThreadId()) }, known = n("Not important"),
            ground = Look1Sample(Look1Node(spoken = "Back"), Look1Place.LEFT_OF), card = Look1Sample(n("Not important"), Look1Place.RIGHT_OF)),
        Look1Page("centre", route = { com.riyo.app.ui.Routes.CENTRE }, known = n("Dio Centre"), ground = Look1Sample(n("Dio Centre"), Look1Place.LEFT_OF),
            card = Look1Sample(Look1Node(spoken = "Search"), Look1Place.INSIDE_TOP_LEFT)),
        Look1Page("behaviour", route = { com.riyo.app.ui.Routes.BEHAVIOUR }, known = n("Behaviour & privacy"), ground = Look1Sample(n("Behaviour & privacy"), Look1Place.LEFT_OF),
            card = Look1Sample(n("Behaviour measurement"), Look1Place.LEFT_OF)),
    )

    /** Look 1 pages (plan N6 "Look 1 pages"): ground and card, plus the layout baseline of the known node and the card's node. */
    val look1 = listOf(
        Look1Page("lio", slot = 2, known = n("Real-life moments, remembered only when you say so."), ground = Look1Sample(n("Lio"), Look1Place.INSIDE_RIGHT)),
        Look1Page("rio", slot = 5, known = n("People in your life"), ground = Look1Sample(n("People in your life"), Look1Place.LEFT_OF)),
        // Restated in the MB-2 build (MB-2 phase 0 R5; under the owner's standing build delegation (Master's pin P-24 of the MB-2 plan)): the Mio tab now
        // opens MIO Home, so its known node is the title W-06 "MIO Home" and its card node the Subscriptions tile W-04 (both approved and
        // always shown there). The same checks; the values are recorded at the MB-2 base (Look1Recorded, the mio entries).
        Look1Page("mio", slot = 4, known = n("MIO Home"), ground = Look1Sample(n("MIO Home"), Look1Place.LEFT_OF),
            cardNode = n("Subscriptions")),
        Look1Page("rio-dates", route = { com.riyo.app.ui.Routes.RIO_DATES }, known = n("Birthdays and dates"), ground = Look1Sample(n("Birthdays and dates"), Look1Place.RIGHT_OF)),
        Look1Page("rio-people", route = { com.riyo.app.ui.Routes.RIO_PEOPLE }, known = n("People"), ground = Look1Sample(n("People"), Look1Place.INSIDE_RIGHT)),
        Look1Page("rio-add", route = { com.riyo.app.ui.Routes.RIO_ADD_SOMEONE }, known = n("Add someone"), ground = Look1Sample(n("Their name"), Look1Place.RIGHT_OF),
            cardNode = Look1Node(tag = "rio-add-name")),
        Look1Page("settings", route = { com.riyo.app.ui.Routes.SETTINGS }, known = n("Settings"), ground = Look1Sample(n("Settings"), Look1Place.LEFT_OF),
            card = Look1Sample(n("Theme"), Look1Place.LEFT_OF), cardNode = n("What should Riyo call you?"), cardNodeKey = "nameField"),
        Look1Page("privacy", route = { com.riyo.app.ui.Routes.PRIVACY }, known = n("Privacy Center"), ground = Look1Sample(n("Privacy Center"), Look1Place.LEFT_OF),
            card = Look1Sample(n("notifications stored on this phone"), Look1Place.LEFT_OF), cardNode = n("notifications stored on this phone")),
    )

    /** The seven visible tab labels, in slot order (ui/RiyoApp.kt topLevel). Restated in the Look 2 build (plan R5 P-39 (7)): the capitals (OC-09 (a)). */
    val labels = listOf("DIO", "FIO", "LIO", "Home", "MIO", "RIO", "TIO")
    /** The seven spoken names, in slot order (OC-10 (a)). */
    val spoken = listOf("Dio", "Fio", "Lio", "Home", "Mio", "Rio", "Tio")
}

/** The clock recipe (plan N6 point 2): wait with autoAdvance on, then pause and advance 400 ms, then idle. */
internal fun Look1Rule.look1Settle(known: Look1Node, timeoutMs: Long = 60_000, also: List<Look1Node> = emptyList()) {
    mainClock.autoAdvance = true
    mainClock.advanceTimeBy(1_500)
    // [also]: the page's sample nodes (131 build, Master's ruling 7): a page whose state is built off the test clock (Fio's
    // SrioViewModel on Dispatchers.Default) shows its header first and its card later, so the capture waits for them too.
    waitUntil(timeoutMs) { known.shown(this) && also.all { it.shown(this) } }
    mainClock.autoAdvance = false
    mainClock.advanceTimeBy(400)
    waitForIdle()
}

internal fun Look1Rule.look1Resume() { mainClock.autoAdvance = true }

/** The text of a node, for the words check before sampling. */
internal fun SemanticsNode.words(): String? = config.getOrNull(SemanticsProperties.Text)?.joinToString("|") { it.text }

/** Source access for the scan tests (comments stripped as ReleaseHardeningScanTest does, strings kept). */
internal object Look1Source {
    val app: File = listOf(File("."), File("app")).first { File(it, "src/main/java/com/riyo/app").isDirectory }
    val main: File = File(app, "src/main/java/com/riyo/app")
    fun src(p: String) = File(main, p).readText().replace("\r\n", "\n")
    fun sha256(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    /** Tokens.kt's frozen blocks (plan N1): RiyoPalette, LightRiyoColors and DarkRiyoColors, each from its first line to its close. */
    fun frozenTokenBlocks(): String {
        val t = src("ui/theme/Tokens.kt").lines()
        fun block(start: String, end: String): String {
            val i = t.indexOfFirst { it.startsWith(start) }; val j = (i until t.size).first { t[it] == end }
            return t.subList(i, j + 1).joinToString("\n")
        }
        return listOf(block("object RiyoPalette {", "}"), block("val LightRiyoColors = RiyoColors(", ")"), block("val DarkRiyoColors = RiyoColors(", ")")).joinToString("\n----\n")
    }

    /**
     * Every string literal in src/main (comments skipped; "..." with escapes and ${...} templates, and raw """...""" strings),
     * as a sorted set. BuildConfigInfo's VERSION literal is left out (build condition 1, M-1 form (a)): the version is held by
     * BuildConfigInfoTest and the version pins, so no version bump moves this set.
     */
    fun literals(): Set<String> {
        val out = sortedSetOf<String>()
        main.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            var t = f.readText().replace("\r\n", "\n")
            if (f.name == "RiyoApplication.kt") t = t.replace(Regex("""(const val VERSION = )"[^"\n]*""""), "$1VERSION_LEFT_OUT")
            scan(t, out)
        }
        return out
    }

    private fun scan(t: String, out: MutableSet<String>) {
        var i = 0
        fun readString(raw: Boolean): String {
            val sb = StringBuilder()
            while (i < t.length) {
                if (raw && t.startsWith("\"\"\"", i)) { i += 3; while (i < t.length && t[i] == '"') { sb.append('"'); i++ }; return sb.toString() }
                if (!raw && t[i] == '"') { i++; return sb.toString() }
                if (!raw && t[i] == '\\' && i + 1 < t.length) { sb.append(t, i, i + 2); i += 2; continue }
                if (t.startsWith("\${", i)) {
                    val start = i; i += 2; var depth = 1
                    while (i < t.length && depth > 0) {
                        when {
                            t.startsWith("\"\"\"", i) -> { i += 3; out += readString(true) }
                            t[i] == '"' -> { i++; out += readString(false) }
                            t[i] == '{' -> { depth++; i++ }
                            t[i] == '}' -> { depth--; i++ }
                            else -> i++
                        }
                    }
                    sb.append(t, start, i); continue
                }
                sb.append(t[i]); i++
            }
            return sb.toString()
        }
        while (i < t.length) {
            when {
                t.startsWith("//", i) -> { while (i < t.length && t[i] != '\n') i++ }
                t.startsWith("/*", i) -> { val e = t.indexOf("*/", i + 2); i = if (e < 0) t.length else e + 2 }
                t.startsWith("\"\"\"", i) -> { i += 3; out += readString(true) }
                t[i] == '"' -> { i++; out += readString(false) }
                t[i] == '\'' -> { i++; while (i < t.length && t[i] != '\'') { if (t[i] == '\\') i++; i++ }; i++ }
                else -> i++
            }
        }
    }
}
