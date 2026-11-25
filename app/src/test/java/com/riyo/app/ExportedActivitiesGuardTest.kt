package com.riyo.app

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
 * App lock security review 25 Nov 2026, H-1 (and L-5). Reads the MERGED manifest this unit-test run was built against, not
 * src/main/AndroidManifest.xml: reading the source manifest alone missed H-1, because Compose's exported PreviewActivity
 * comes from a debug-only library (debugImplementation ui-tooling) and appears only after merging.
 *
 * The file is the one the Android Gradle plugin names in com/android/tools/test_config.properties (android_merged_manifest:
 * build/intermediates/packaged_manifests/<variant>/process<Variant>ManifestForPackage/AndroidManifest.xml), the manifest that
 * is packaged into the APK after every library manifest and the build-type manifest (src/debug) are merged. Robolectric
 * reads the same file. Under testDebugUnitTest it is the debug APK's manifest; under testReleaseUnitTest the release one.
 *
 * Fails unless the exported activities (activities and activity-aliases) are exactly MainActivity, HealthRationaleActivity
 * (Health Connect's rationale page, Android 13 and older) and the ViewPermissionUsageActivity alias (Android 14 and newer,
 * which keeps its system-only permission). A new exported activity needs a security review and changes this list with it.
 */
class ExportedActivitiesGuardTest {
    private val app: File = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").exists() }.canonicalFile
    private val androidNs = "http://schemas.android.com/apk/res/android"

    private val allowedExported = sortedSetOf(
        "com.riyo.app.MainActivity",
        "com.riyo.app.HealthRationaleActivity",
        "com.riyo.app.ViewPermissionUsageActivity",
    )

    private class Component(val tag: String, val name: String, val exported: Boolean, val permission: String?)

    private val manifestFile: File by lazy {
        val stream = javaClass.classLoader?.getResourceAsStream("com/android/tools/test_config.properties")
        assertNotNull(
            "com/android/tools/test_config.properties is not on the unit-test classpath (unitTests.isIncludeAndroidResources must stay true)",
            stream,
        )
        val props = Properties().apply { stream!!.use { load(it) } }
        val path = props.getProperty("android_merged_manifest")
        assertNotNull("test_config.properties names no android_merged_manifest", path)
        val f = File(path!!).let { if (it.isAbsolute) it else File(app, path) }
        assertTrue("the merged manifest named by test_config.properties does not exist: $f", f.isFile)
        f
    }

    private val root: Element by lazy {
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(manifestFile).documentElement
    }

    private fun Element.children(tag: String? = null): List<Element> {
        val out = ArrayList<Element>()
        val nodes = childNodes
        for (i in 0 until nodes.length) (nodes.item(i) as? Element)?.let { if (tag == null || it.tagName == tag) out += it }
        return out
    }

    private fun Element.android(attr: String): String? = getAttributeNS(androidNs, attr).takeIf { hasAttributeNS(androidNs, attr) }

    /** Every component directly under <application>. Exported: android:exported="true", or (attribute absent) any intent filter,
     *  which is the platform default below Android 12 (minSdk is 26). */
    private val components: List<Component> by lazy {
        val application = root.children("application").single()
        application.children().filter { it.tagName in setOf("activity", "activity-alias", "service", "receiver", "provider") }.map { e ->
            val name = e.android("name").orEmpty()
            val explicit = e.android("exported")
            val exported = if (explicit != null) explicit == "true" else e.children("intent-filter").isNotEmpty()
            Component(e.tagName, name, exported, e.android("permission"))
        }
    }

    private val activities get() = components.filter { it.tag == "activity" || it.tag == "activity-alias" }

    @Test fun theFileRead_isTheMergedManifest_notTheSourceOne() {
        assertEquals("com.riyo.app", root.getAttribute("package"))
        assertTrue("MainActivity missing from $manifestFile", activities.any { it.name == "com.riyo.app.MainActivity" })
        // Components that only libraries declare: present only after merging, so the guard is never reading src/main alone.
        listOf("androidx.startup.InitializationProvider", "androidx.profileinstaller.ProfileInstallReceiver").forEach { lib ->
            assertTrue("$lib is not in $manifestFile, so it is not the merged manifest", components.any { it.name == lib })
        }
    }

    @Test fun exportedActivities_inTheMergedManifest_areExactlyTheThreeRiyoIntends() {
        val exported = activities.filter { it.exported }.map { it.name }.toSortedSet()
        assertEquals(
            "exported activities in $manifestFile differ from the intended set. A new one is a way into Riyo's screens " +
                "outside MainActivity: remove it in src/debug/AndroidManifest.xml (tools:node=\"remove\") or set " +
                "android:exported=\"false\", or, if it is intended, review it and change this list",
            allowedExported, exported,
        )
    }

    @Test fun composePreviewActivity_isNotInTheMergedManifestAtAll() {
        assertFalse(
            "androidx.compose.ui.tooling.PreviewActivity is in $manifestFile (H-1: it can draw any Riyo screen with live data)",
            components.any { it.name == "androidx.compose.ui.tooling.PreviewActivity" },
        )
    }

    @Test fun composeTestActivity_ifDeclared_isNotExported() {
        components.filter { it.name == "androidx.activity.ComponentActivity" }.forEach {
            assertFalse("androidx.activity.ComponentActivity is exported in $manifestFile (L-5)", it.exported)
        }
    }

    @Test fun healthConnectAlias_keepsItsSystemOnlyPermission() {
        val alias = activities.single { it.name == "com.riyo.app.ViewPermissionUsageActivity" }
        assertEquals("activity-alias", alias.tag)
        assertEquals("android.permission.START_VIEW_PERMISSION_USAGE", alias.permission)
    }
}
