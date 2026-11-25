package com.riyo.app.applock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory

/**
 * H-1 (app lock security review, 25 Nov 2026), Core Amendment D clauses (5), (7) and (12): every way onto Riyo's screens goes
 * through the gate. A library can add an exported activity through manifest merging (Compose's ui-tooling PreviewActivity did,
 * in debug builds), and [AppLockScanTest] reads only the source manifest. So this reads the manifest that is PACKAGED into the
 * APK of the variant under test: the merged one, the same file Robolectric is given (`android_merged_manifest` in the Android
 * Gradle plugin's `test_config.properties`, on the unit-test classpath because `unitTests.isIncludeAndroidResources = true`).
 * In `testDebugUnitTest` that is the debug APK's manifest (processDebugManifestForPackage); in `testReleaseUnitTest` the release one.
 */
class MergedManifestExportTest {
    private val ns = "http://schemas.android.com/apk/res/android"
    /** The only screens another app may open: both are inside the gate, and the alias opens the Health Connect page. */
    private val gated = setOf("com.riyo.app.MainActivity", "com.riyo.app.HealthRationaleActivity", "com.riyo.app.ViewPermissionUsageActivity")

    private fun packagedManifest(): File {
        val config = javaClass.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties")
        assertNotNull("the Android Gradle plugin's unit-test config is on the test classpath", config)
        val path = Properties().apply { config!!.use { load(it) } }.getProperty("android_merged_manifest")
        assertNotNull("test_config.properties names the packaged manifest", path)
        val file = listOf(File(path!!), File("app", path)).firstOrNull { it.isFile }
        assertNotNull("the packaged manifest exists: $path", file)
        return file!!
    }

    private val manifest by lazy {
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(packagedManifest()).documentElement
    }
    private fun elements(tag: String): List<Element> = manifest.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as Element } }
    private fun Element.attr(name: String): String = getAttributeNS(ns, name)
    /** Exported as Android reads it: the attribute if present, otherwise (the rule before Android 12) any intent filter. */
    private fun Element.exported(): Boolean = attr("exported").let { if (it.isNotEmpty()) it == "true" else getElementsByTagName("intent-filter").length > 0 }
    private val activities get() = elements("activity") + elements("activity-alias")

    @Test fun h1_onlyTheGatedActivitiesAreExported_inTheManifestPackagedIntoTheApk() {
        assertEquals("com.riyo.app", manifest.getAttribute("package"))
        // Never vacuous: a merged manifest carries library components the source manifest does not have.
        val all = (activities + elements("service") + elements("receiver") + elements("provider")).map { it.attr("name") }
        assertTrue("this is the merged manifest (library components present): $all", all.any { !it.startsWith("com.riyo.app.") })
        assertTrue("sanity: both Riyo activities are there", activities.map { it.attr("name") }.containsAll(setOf("com.riyo.app.MainActivity", "com.riyo.app.HealthRationaleActivity")))
        val exported = activities.filter { it.exported() }.map { it.attr("name") }.toSet()
        assertEquals("exported activities: a new one is a new way in, and must go through the app lock", gated, exported)
    }

    @Test fun h1_composePreviewActivity_isNotInTheApk() {
        assertFalse("androidx.compose.ui.tooling.PreviewActivity can draw any Riyo screen outside the lock",
            activities.any { it.attr("name") == "androidx.compose.ui.tooling.PreviewActivity" })
    }

    @Test fun h1_theAliasOpensTheGatedHealthConnectPage_andNeedsTheSystemPermission() {
        val alias = elements("activity-alias")
        assertEquals(listOf("com.riyo.app.ViewPermissionUsageActivity"), alias.map { it.attr("name") })
        assertEquals("com.riyo.app.HealthRationaleActivity", alias.single().attr("targetActivity"))
        assertEquals("android.permission.START_VIEW_PERMISSION_USAGE", alias.single().attr("permission"))
    }

    @Test fun h1_inADebugBuild_theTestHostActivityIsDeclaredButNotExported() {
        if (manifest.getElementsByTagName("application").let { (it.item(0) as Element).attr("debuggable") } != "true") return   // release: not there at all
        val host = activities.filter { it.attr("name") == "androidx.activity.ComponentActivity" }
        assertEquals("declared once (Robolectric's Compose tests start it)", 1, host.size)
        assertEquals("not exported", "false", host.single().attr("exported"))
    }
}
