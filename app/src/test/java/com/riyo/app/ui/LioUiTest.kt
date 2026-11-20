package com.riyo.app.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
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
 * Lio in the real app: a synthetic payment → Home asks one question → Yes → remembered. XF-02: Fio's screen periods
 * around it are stored but Lio reads none of them (no quiet stretch, no phone numbers on the Moment).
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

    @Test fun homeAsksOnceAndYesRemembers() {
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
        compose.waitUntil(15_000) { allText().any { it == "Was this a coffee break?" } }
        val shown = allText()
        assertTrue("the kind of place", shown.contains("Café"))
        assertTrue("Contract v4 Decision 10: never a merchant name on Home", shown.none { it.contains("Lantern", ignoreCase = true) })
        assertTrue("never an amount on Home", shown.none { it.contains("350") })
        compose.onAllNodes(hasText("☕ Yes")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(5_000) { allText().any { it == "How was it?" } }
        assertTrue("still no merchant on Home", allText().none { it.contains("Lantern", ignoreCase = true) })
        compose.onAllNodes(hasText("❤️ Loved")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        val m = runBlocking { app.container.lio.observeMemories().first() }
        assertEquals(1, m.size); assertEquals("Lantern Coffee House", m[0].placeLabel)
        assertNull("XF-Q1: no phone numbers on a new Moment, null not 0", m[0].phoneActiveMin); assertNull(m[0].unlocks)
    }
}
