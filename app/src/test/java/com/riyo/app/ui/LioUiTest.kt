package com.riyo.app.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Lio in the real app: a synthetic payment → one open question → Home asks nothing (S6a, S6-6) → the Lio screen asks →
 * Yes → "How was it?" → remembered. XF-02: Fio's screen periods around it are stored but Lio reads none of them (no quiet
 * stretch, no phone numbers on the Moment).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class LioUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    @Test fun homeAsksNothing_theLioScreenAsksOnce_andYesRemembers() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)          // Robolectric never binds a listener
        // A fixed evening (yesterday 7:40 PM), so the outcome never depends on what time the suite runs.
        val pay = java.time.LocalDate.now().minusDays(1).atTime(19, 40).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            c.settings.setLio(enabled = true)
            c.repository.ingest(RawNotification("p1", "com.synthetic.bank", "Synthetic Bank", "Transaction alert", "Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI.", postedAt = pay))
            val S = BehaviourRepository.KIND_SCREEN
            c.database.usage().insertSessions(listOf(
                UsageSessionEntity(packageName = "", start = pay - 80 * 60_000L, end = pay - 60 * 60_000L, kind = S),
                UsageSessionEntity(packageName = "", start = pay - 2 * 60_000L, end = pay + 60_000L, kind = S),
                UsageSessionEntity(packageName = "", start = pay + 70 * 60_000L, end = pay + 90 * 60_000L, kind = S),
            ))
            c.lio.scan()
            // Riyo may already have found it in the background; either way there is exactly one open question.
            val open = c.lio.observeOpen().first()
            assertEquals(1, open.size)
            // XF-02: the screen periods above are Fio's own and are not read: the payment alone, timed at the payment.
            assertEquals(listOf(com.riyo.app.domain.lio.SignalType.PAYMENT), open.single().evidence.map { it.type })
            assertEquals(pay, open.single().start); assertEquals(pay, open.single().end)
        }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        // Home (the signed Home under Robolectric): wait for the shell, then let Home's flows settle.
        com.riyo.app.look2.Look2Bar.waitFor(compose, "Lio", 15_000) // Look 2 plan R5 P-19: the shell, by the Lio slot
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        // S6a: Home asks nothing, although one question is open: no card, no "How was it?", no "to confirm" count.
        val home = allText()
        assertTrue("no Lio question on Home: ${home.joinToString(" | ")}", home.none { it == "Was this a coffee break?" || it == "A moment to confirm, if you like" })
        assertTrue("no Yes on Home", compose.onAllNodes(hasText("☕ Yes")).fetchSemanticsNodes().isEmpty())
        assertTrue("no How was it? on Home", home.none { it == "How was it?" })
        assertTrue("no question count on Home", home.none { it.contains("waiting for your yes") || it == "to confirm" })
        assertTrue("Contract v4 Decision 10: never a merchant name on Home", home.none { it.contains("Lantern", ignoreCase = true) })
        assertEquals("the question is still open, unanswered", 1, runBlocking { app.container.lio.observeOpen().first() }.size)
        // The Lio screen asks it, once.
        com.riyo.app.look2.Look2Bar.tap(compose, "Lio")
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(15_000) { allText().any { it == "Was this a coffee break?" } }
        val lio = allText()
        assertTrue("this is the Lio screen", lio.contains("Real-life moments, remembered only when you say so."))
        assertEquals("asked once", 1, lio.count { it == "Was this a coffee break?" })
        assertTrue("never an amount", lio.none { it.contains("350") })
        compose.onAllNodes(hasText("☕ Yes")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(5_000) { allText().any { it == "How was it?" } }
        // Only the rate card shows "❤️ Loved" here (the Moment sheet with its rating chips is not open), so the click target is that card.
        assertEquals("one Loved chip, on the rate card", 1, compose.onAllNodes(hasText("❤️ Loved")).fetchSemanticsNodes().size)
        compose.onAllNodes(hasText("❤️ Loved")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        // The rate card's onRate calls vm.rate(id, LOVED) and closes the card in the same handler: the click reached it.
        compose.waitUntil(5_000) { allText().none { it == "How was it?" } }
        // vm.rate runs on viewModelScope (the Android main looper) and resumes there after each Room call. A condition that only
        // reads the database never lets that looper run, so idle the app on every poll (as allText() does for the waits above).
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            runBlocking { app.container.lio.observeMemories().first() }.firstOrNull()?.rating == com.riyo.app.domain.lio.Rating.LOVED
        }
        val m = runBlocking { app.container.lio.observeMemories().first() }
        assertEquals(1, m.size); assertEquals("Lantern Coffee House", m[0].placeLabel)
        assertEquals("the rating is saved as Loved", com.riyo.app.domain.lio.Rating.LOVED, m[0].rating)
        assertEquals("the yes was given on the Lio screen", com.riyo.app.domain.lio.ConfirmationSource.PROMPT_YES, m[0].confirmationSource)
        assertTrue("nothing left open", runBlocking { app.container.lio.observeOpen().first() }.isEmpty())
        assertNull("XF-Q1: no phone numbers on a new Moment, null not 0", m[0].phoneActiveMin); assertNull(m[0].unlocks)
    }
}
