package com.riyo.app.rt1

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.repository.AndroidUsageSource
import com.riyo.app.data.repository.UsageSourceUnavailable
import com.riyo.app.domain.behaviour.UsageKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowUsageStatsManager

/**
 * U1, S2a F-2: with Usage access gone, the platform may answer "nothing" instead of refusing. AndroidUsageSource checks access
 * a second time after the read, so "nothing" while access is off is a failed read (UsageSourceUnavailable), never an empty
 * answer that would read as zero use or a quiet period. With access on, an empty answer is still an answer.
 *
 * Robolectric's own UsageStatsManager answers whatever the access state (as such a platform does); the access state is set
 * through its AppOpsManager. Synthetic package names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class U1AndroidUsageSourceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val source = AndroidUsageSource(context)
    private val t0 = 1_790_000_000_000L
    private val hour = 3_600_000L

    private fun usageAccess(mode: Int) = shadowOf(context.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName, mode)

    private fun androidRecorded(pkg: String, at: Long, type: Int) = shadowOf(context.getSystemService(UsageStatsManager::class.java))
        .addEvent(ShadowUsageStatsManager.EventBuilder.buildEvent().setPackage(pkg).setClass("Main").setTimeStamp(at).setEventType(type).build())

    @Test fun nothingWhileUsageAccessIsOffIsAFailedRead() {
        usageAccess(AppOpsManager.MODE_IGNORED)
        assertFalse("precondition: Usage access reads as off", source.hasAccess())
        val failure = try {
            source.events(t0, t0 + hour)
            null
        } catch (e: UsageSourceUnavailable) {
            e
        }
        assertNotNull("an empty answer with Usage access off must fail, not read as zero use", failure)
    }

    @Test fun nothingWithUsageAccessOnIsAnAnswer() {
        usageAccess(AppOpsManager.MODE_ALLOWED)
        assertTrue("precondition: Usage access reads as on", source.hasAccess())
        assertTrue("Android answered and there was nothing", source.events(t0, t0 + hour).isEmpty())
    }

    @Test fun eventsWithUsageAccessOnAreRead() {
        usageAccess(AppOpsManager.MODE_ALLOWED)
        androidRecorded("synthetic.app.one", t0 + 60_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        androidRecorded("synthetic.app.one", t0 + 120_000L, UsageEvents.Event.ACTIVITY_PAUSED)
        val read = source.events(t0, t0 + hour)
        assertEquals(listOf(UsageKind.RESUMED, UsageKind.PAUSED), read.map { it.kind })
        assertEquals(listOf(t0 + 60_000L, t0 + 120_000L), read.map { it.ts })
        assertEquals(listOf("synthetic.app.one", "synthetic.app.one"), read.map { it.packageName })
    }
}
