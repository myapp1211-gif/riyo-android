package com.riyo.app.ui.dio.centre

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import com.riyo.app.domain.engine.ChannelCount
import com.riyo.app.domain.engine.ChannelCountSource
import com.riyo.app.domain.engine.NoisyChannelGuide
import com.riyo.app.service.AppIdentityResolver
import com.riyo.app.ui.Nav
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A14 §2.11: the noisy-channel guide card in the Centre's Suggestions (counts from a fake source, launcher faked). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class ChannelGuideTest {
    private companion object { val counter = java.util.concurrent.atomic.AtomicInteger() }

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class FakeSource(var counts: List<ChannelCount>) : ChannelCountSource {
        override fun counts(now: Long) = counts
        override val changes: StateFlow<Int> = MutableStateFlow(0)
    }

    private val opened = ArrayList<Pair<String, String>>()
    private val liveSource = ChannelGuideSeams.source
    private val liveLauncher = ChannelGuideSeams.launcher

    @Before fun fakes() {
        ChannelGuideSeams.launcher = ChannelSettingsLauncher { _, pkg, ch -> opened += pkg to ch }
    }
    @After fun restore() {
        ChannelGuideSeams.source = liveSource; ChannelGuideSeams.launcher = liveLauncher
        quiesce()
    }

    /**
     * The screen's view models and the app's own collectors keep Room flows running on background threads. When the test ends
     * Robolectric resets its SQLite shadow; a query still in flight then fails with "Illegal connection pointer", that error
     * escapes as an uncaught exception, and the NEXT test fails before it starts (UncaughtExceptionsBeforeTest, at random, more
     * often under load). Stop the collectors and wait until every disk-io thread is idle before the test is allowed to end.
     */
    private fun quiesce() {
        val container = ApplicationProvider.getApplicationContext<RiyoApplication>().container
        container.appScope.coroutineContext[Job]?.cancel()
        compose.activity.viewModelStore.clear()
        // Room's query executor is the arch disk-io pool: 4 threads. Four tasks that wait for each other can only all start once
        // every thread has finished what it was doing.
        val pool = 4
        val barrier = java.util.concurrent.CyclicBarrier(pool)
        val done = java.util.concurrent.CountDownLatch(pool)
        repeat(pool) { container.database.queryExecutor.execute { runCatching { barrier.await(15, java.util.concurrent.TimeUnit.SECONDS) }; done.countDown() } }
        assertTrue("the database threads did not go idle", done.await(20, java.util.concurrent.TimeUnit.SECONDS))
    }

    private fun open(vararg counts: ChannelCount) {
        ChannelGuideSeams.source = FakeSource(counts.toList())
        compose.setContent { RiyoTheme(dark = false) { CentreSuggestionsScreen(Nav(rememberNavController())) } }
    }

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

    // The settings store lives on across tests in one run, so each test gets its own package: a dismissal in one never hides another's card.
    private val pkg = "com.example.chatty" + counter.incrementAndGet()
    private val title = ChannelGuideText.title(AppIdentityResolver.fallbackName(pkg))
    private val noisy = ChannelCount(pkg, "ongoing_sync", 14)

    private fun waitForCard() = compose.waitUntil(15_000) { compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun aNoisyChannelGetsOneCardWithTheSignedLineAndTheCount() {
        open(noisy)
        waitForCard()
        compose.onNodeWithText(title).assertExists()
        val t = shown()
        assertTrue(t.any { it.contains(ChannelGuideText.CHOICE) && it.contains("14 updates seen recently") })
        compose.onNodeWithText(ChannelGuideText.action(AppIdentityResolver.fallbackName(pkg))).assertExists()
        // The count never reads as a score, and no Dio-family concept names appear.
        val all = t.joinToString(" | ")
        assertTrue(!Regex("""(?i)\b(scores?|streaks?|productivity)\b""").containsMatchIn(all))
        assertTrue(!Regex("""\b(Situations|Threads|Changes|Fio|Lio|Mio|Rio|Pio|Tio)\b""").containsMatchIn(all))
    }

    @Test fun theCardCarriesNoNotificationContent() {
        open(noisy)
        waitForCard()
        val allowed = setOf(title, ChannelGuideText.action(AppIdentityResolver.fallbackName(pkg)), ChannelGuideText.NEVER_CHANGES, "Not now", "Why", "Less")
        shown().filter { it.contains(AppIdentityResolver.fallbackName(pkg)) || it.contains("update") }.forEach {
            assertTrue("unexpected text on the guide: $it", it in allowed || it.startsWith("14 updates seen recently"))
        }
    }

    @Test fun belowTheThresholdThereIsNoCard() {
        open(ChannelCount(pkg, "ongoing_sync", NoisyChannelGuide.THRESHOLD_UPDATES - 1))
        compose.waitForIdle()
        Thread.sleep(500); compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun theOpenButtonCallsTheLauncherWithThatPackageAndChannelThenRetiresTheCard() {
        open(noisy, ChannelCount(pkg, "other_channel", 20))
        waitForCard()
        assertEquals(2, compose.onAllNodes(hasText(title)).fetchSemanticsNodes().size)       // two channels of one app, two cards
        compose.onAllNodesWithText(ChannelGuideText.action(AppIdentityResolver.fallbackName(pkg))).onFirst().performClick()   // most updates first: other_channel
        assertEquals(listOf(pkg to "other_channel"), opened)
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(title)).fetchSemanticsNodes().size == 1 }
    }

    @Test fun notNowHidesThatChannelOnlyAndOpensNothing() {
        open(noisy)
        waitForCard()
        compose.onNode(hasText("Not now") and hasAnyAncestor(hasTestTag(CHANNEL_GUIDE_TAG))).performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty() }
        assertTrue("dismiss must not open any app's settings", opened.isEmpty())
    }

    @Test fun theBadgeCountIncludesTheGuides() {
        val base = suggestionCount(false, false, false, false, false, false, false, false, 0, 0)
        assertEquals(base + 2, suggestionCount(false, false, false, false, false, false, false, false, 0, 0, channelGuides = 2))
        assertEquals(1, suggestionCount(false, false, false, false, false, false, false, false, 0, 0, channelGuides = 1))
    }

    @Test fun theGuideCodeNeverWritesAnotherAppsSettings() {
        val dir = java.io.File("src/main/java/com/riyo/app")
        val files = listOf("ui/dio/centre/ChannelGuide.kt", "domain/engine/NoisyChannelGuide.kt", "service/OngoingChannelCounts.kt")
        files.forEach { f ->
            val text = java.io.File(dir, f).readText()
            listOf("updateNotificationChannel", "createNotificationChannel", "deleteNotificationChannel", "setNotificationPolicy", "NotificationManager", "putExtra(", "Settings.Secure", "Settings.System").forEach {
                assertTrue("$f must not use $it", !text.contains(it))
            }
        }
    }
}
