package com.riyo.app.service

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Source identity (I*): the package name is the identity; the label and icon come from the phone, cached; unknown never crashes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppIdentityResolverTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun setUp() {
        AppIdentityResolver.clear()
        val pm = Shadows.shadowOf(context.packageManager)
        pm.installPackage(PackageInfo().apply {
            packageName = "in.amazon.mShop.android.shopping"
            applicationInfo = ApplicationInfo().apply { packageName = "in.amazon.mShop.android.shopping"; nonLocalizedLabel = "Amazon" }
        })
        pm.setApplicationIcon("in.amazon.mShop.android.shopping", android.graphics.drawable.ColorDrawable(android.graphics.Color.rgb(255, 153, 0)))
    }

    @Test fun i1_anInstalledAppResolvesToItsOwnName() {
        assertEquals("Amazon", AppIdentityResolver.label(context, "in.amazon.mShop.android.shopping", fallback = "Shopping"))
        assertTrue(AppIdentityResolver.isInstalled(context, "in.amazon.mShop.android.shopping"))
    }

    @Test fun i2_unknownOrUninstalled_fallsBack_neverCrashes() {
        assertEquals("the name stored when it arrived", "Old App", AppIdentityResolver.label(context, "com.gone.app", fallback = "Old App"))
        assertEquals("or the package's last part", "App", AppIdentityResolver.label(context, "com.gone.app"))
        assertNull(AppIdentityResolver.icon(context, "com.gone.app"))
        assertFalse(AppIdentityResolver.isInstalled(context, "com.gone.app"))
    }

    @Test fun i3_iconsAreDecodedOnce_andCached() {
        val first = AppIdentityResolver.icon(context, "in.amazon.mShop.android.shopping")
        assertNotNull(first)
        assertSame("cached, not decoded again", first, AppIdentityResolver.icon(context, "in.amazon.mShop.android.shopping"))
        assertSame(first, AppIdentityResolver.cachedIcon("in.amazon.mShop.android.shopping"))
        assertEquals(AppIdentityResolver.ICON_PX, first!!.width)
    }

    @Test fun i4_thePackageIsTheIdentity_notTheName() {
        // Two different apps may share a name; the package keeps them apart. A stored name never overrides the phone's.
        assertEquals("Amazon", AppIdentityResolver.label(context, "in.amazon.mShop.android.shopping", fallback = "Something else"))
        assertEquals("Amazon", AppIdentityResolver.label(context, "com.other.amazon", fallback = "Amazon"))
        assertNull("a different package has no icon of its own here", AppIdentityResolver.icon(context, "com.other.amazon"))
    }
}
