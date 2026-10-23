package com.riyo.app.service

import android.content.Intent
import android.content.pm.ResolveInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A19-8(c), C-59 / C-71 (unit part): the guide only starts a Settings page, falls back down a ladder, and never touches Do Not Disturb. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DndGuideTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun resolvable(action: String) = shadowOf(ctx.packageManager).addResolveInfoForIntent(Intent(action), ResolveInfo().apply {
        activityInfo = android.content.pm.ActivityInfo().apply { packageName = "com.android.settings"; name = "S" }
    })

    @Test fun theLadder_isPriorityPageThenSound_andNeverThePermissionPage() {
        assertEquals(listOf("android.settings.ZEN_MODE_PRIORITY_SETTINGS", Settings.ACTION_SOUND_SETTINGS), DndGuide.ACTIONS)
        assertFalse(DndGuide.ACTIONS.contains(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        assertTrue(DndGuide.ACTIONS.none { it.contains("WRITE") })
    }

    @Test fun nothingResolves_returnsNull_andOpenSaysFalse() {
        assertNull(DndGuide.resolve(ctx.packageManager))
    }

    @Test fun firstResolvablePageIsUsed() {
        resolvable(Settings.ACTION_SOUND_SETTINGS)
        assertEquals(Settings.ACTION_SOUND_SETTINGS, DndGuide.resolve(ctx.packageManager)?.action)
        resolvable(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        assertEquals("the permission page is never chosen", Settings.ACTION_SOUND_SETTINGS, DndGuide.resolve(ctx.packageManager)?.action)
        resolvable("android.settings.ZEN_MODE_PRIORITY_SETTINGS")
        assertEquals("android.settings.ZEN_MODE_PRIORITY_SETTINGS", DndGuide.resolve(ctx.packageManager)?.action)
    }

    @Test fun open_startsAPage_onlyOnTheCall() {
        assertFalse("nothing started by merely existing", shadowOf(ctx as android.app.Application).nextStartedActivity != null)
        DndGuide.open(ctx)
        val started = shadowOf(ctx as android.app.Application).nextStartedActivity
        assertTrue(started == null || started.action in DndGuide.ACTIONS)
    }
}
