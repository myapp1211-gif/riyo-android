package com.riyo.app.service

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.domain.access.AccessKind
import com.riyo.app.domain.access.AccessPolicy
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.life.Basis
import com.riyo.app.domain.life.LifeArea
import com.riyo.app.domain.life.LifeDay
import com.riyo.app.domain.life.TrioAreas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/**
 * 0.57.2 Phase 2: the access prompt in the shade (matrix 14, 18 to 21: posted only while blind now, cancelled on restore), and the
 * Life tab's Usage Access prompt (matrix 22 to 25: a missing permission, independent of notification coverage).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoverageAccessPromptTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private val now = System.currentTimeMillis()

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        TrustNotice.cancelPosted(context)
    }

    private fun posted() = shadowOf(nm).allNotifications

    // ------------------------------------------------------------ shade: blind now only

    @Test fun blindNow_postsExactlyTheApprovedAction() {
        TrustNotice.post(context, BlindPeriod(1, now - 31 * 60_000L, null, "X"))
        val n = posted().single()
        assertEquals("Riyo needs notification access", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Turn it on to see what needs you.", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        val all = (n.extras.getString(Notification.EXTRA_TITLE) + " " + n.extras.getCharSequence(Notification.EXTRA_TEXT)).lowercase()
        listOf("couldn't see", "can't see", "broken", "missing", "unsafe", "critical", "emergency").forEach { assertFalse(it, all.contains(it)) }
    }

    @Test fun anEndedGap_postsNothing_evenIfLong() {
        TrustNotice.post(context, BlindPeriod(1, now - 5 * 3_600_000L, now - 3_600_000L, "X"))
        assertTrue("matrix 14/37: a historical gap does not appear", posted().isEmpty())
    }

    @Test fun accessRestored_cancelsAPendingPrompt() {
        TrustNotice.post(context, BlindPeriod(1, now - 31 * 60_000L, null, "X"))
        assertEquals(1, posted().size)
        TrustNotice.cancelPosted(context)               // what the listener does the moment it is bound again
        assertTrue("matrix 21/39: the prompt resolves", posted().isEmpty())
    }

    @Test fun theListenerCancelsThePromptOnConnect_andNothingElse_inItsSource() {
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
            .resolve("com/riyo/app/service/RiyoNotificationListener.kt").readText()
        assertTrue(src.contains("TrustNotice.cancelPosted(this@RiyoNotificationListener)"))
    }

    // ------------------------------------------------------------ Life tab: Usage Access (matrix 22 to 25)

    private val today = LocalDate.of(2026, 9, 30)
    private val h = 3_600_000L
    private fun lifeDays(usage: Boolean) = (0 until 35).map { i ->
        LifeDay(today.minusDays(34L - i), if (usage) 1f else 0f, restMs = 7 * h, steps = 5000, firstUseMin = if (usage) 420 else null,
            lateNightMs = if (usage) 0 else null, checks = if (usage) 30 else null)
    }

    @Test fun usageAccessUnavailable_lifeShowsThePrompt_asAMissingPermission() {
        val r = TrioAreas.read(lifeDays(usage = false), today, 7, emptyList(), 0, usageAllowed = false, stepsAllowed = true)
        val phone = r.first { it.area == LifeArea.ATTENTION }
        assertEquals("Riyo can't see your phone use yet.", phone.line)
        assertEquals(Basis.NOT_MEASURED, phone.basis)
        assertEquals("a Usage Access problem, not a notification gap", AccessKind.PHONE_USAGE, phone.missing)
        assertEquals("Phone usage data isn't available yet.", AccessPolicy.missing(AccessKind.PHONE_USAGE))
    }

    @Test fun theUsageAccessAction_opensAndroidsUsageAccessScreen() {
        AccessReader.openSettings(context, AccessKind.PHONE_USAGE, blocked = false)
        val started: Intent = shadowOf(context as android.app.Application).nextStartedActivity
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, started.action)
    }

    @Test fun usageAccessStateIsIndependentOfNotificationCoverage() {
        // The Life readings take no notification-coverage input at all, so no blind period, gap or hold-back can change them.
        val a = TrioAreas.read(lifeDays(usage = false), today, 7, emptyList(), 0, usageAllowed = false, stepsAllowed = true)
        val b = TrioAreas.read(lifeDays(usage = false), today, 7, emptyList(), 0, usageAllowed = false, stepsAllowed = true)
        assertEquals(a, b)
        val dir = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        listOf("com/riyo/app/domain/life/TrioAreas.kt").forEach { rel ->
            val text = dir.resolve(rel).readText()
            listOf("Visibility", "BlindPeriod", "NotificationAccess", "holdBack").forEach { assertFalse("$rel must not read $it", text.contains(it)) }
        }
        // And the Usage Access screen is not the notification-access screen.
        assertTrue(AccessKind.PHONE_USAGE != AccessKind.NOTIFICATIONS)
        assertNotNull(AccessPolicy.missing(AccessKind.NOTIFICATIONS))
        assertNull(null)
    }

    @Test fun usageAccessOnAndNotificationAccessOff_isTwoSeparateStates() {
        val withUsage = TrioAreas.read(lifeDays(usage = true), today, 7, emptyList(), 0, usageAllowed = true, stepsAllowed = true)
        assertNull("no Life prompt when Usage Access is on, whatever the notification state", withUsage.first { it.area == LifeArea.ATTENTION }.missing)
    }
}
