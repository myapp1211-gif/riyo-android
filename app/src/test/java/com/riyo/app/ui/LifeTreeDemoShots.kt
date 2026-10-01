package com.riyo.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.riyo.app.domain.life.DemoWeeks
import com.riyo.app.domain.life.LifeZoom
import com.riyo.app.domain.life.TrioScenes
import com.riyo.app.domain.life.TrioView
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.ui.life.LivingTree
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Opt-in visual QA (-PriyoScreens=true): Trio's living tree for the SYNTHETIC demo weeks and an empty
 * install, across ranges. Test-only sample data; never shipped, never shown as a user's own.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h740dp-xxhdpi")
class LifeTreeDemoShots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun livingTrees() {
        Assume.assumeTrue(System.getProperty("riyo.screens") == "true")
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        val zone = ZoneId.of("Asia/Kolkata"); val end = LocalDate.of(2026, 9, 30)
        fun keep(d: LocalDate, t: ExperienceType, id: Long) = LioMemory(id = id,
            start = d.atTime(18, 0).atZone(zone).toInstant().toEpochMilli(), end = d.atTime(19, 0).atZone(zone).toInstant().toEpochMilli(),
            placeKey = null, placeLabel = null, experienceType = t, category = null, evidenceSummary = "", confirmationSource = ConfirmationSource.MANUAL)
        val memories = listOf(keep(end, ExperienceType.SOCIAL, 1), keep(end.minusDays(3), ExperienceType.WORKOUT, 2),
            keep(end.minusDays(9), ExperienceType.OUTDOOR, 3), keep(end.minusDays(12), ExperienceType.MEETING, 4), keep(end.minusDays(20), ExperienceType.TRAVEL, 5))
        val kind = androidx.compose.runtime.mutableStateOf<DemoWeeks.Kind?>(DemoWeeks.Kind.RESTORATIVE)
        val zoom = androidx.compose.runtime.mutableStateOf(LifeZoom.MONTH)
        val growth = androidx.compose.runtime.mutableStateOf<Float?>(null)
        compose.setContent {
            RiyoTheme(dark = false) {
                val k = kind.value
                val rs = k?.let { DemoWeeks.states(it, end, zone) }.orEmpty()
                val days = k?.let { DemoWeeks.days(it, end, zone) }.orEmpty()
                val lights = if (k == null) emptyList() else TrioView.lights(zoom.value, end, zone, memories)
                val scene = TrioScenes.of(zoom.value, end, zone, rs.lastOrNull(), rs.map { it.state }, days, lights).let { s -> growth.value?.let { s.copy(growth = it) } ?: s.copy(growth = 1f) }
                LivingTree(scene, 20261001L, Modifier.fillMaxSize())
            }
        }
        fun shot(name: String) {
            compose.waitForIdle()
            val root = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bmp))
            File(File("build/riyo-screens").apply { mkdirs() }, "trio_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        DemoWeeks.Kind.entries.forEach { k -> kind.value = k; zoom.value = LifeZoom.MONTH; shot("month_${k.name.lowercase()}") }
        kind.value = DemoWeeks.Kind.RESTORATIVE
        LifeZoom.entries.forEach { z -> zoom.value = z; shot("range_${z.name.lowercase()}") }
        kind.value = null; zoom.value = LifeZoom.MONTH; shot("empty")
        // It grows from the roots: the same month at five stages of knowing you.
        kind.value = DemoWeeks.Kind.RESTORATIVE
        listOf(0f, 0.05f, 0.2f, 0.5f, 1f).forEach { g -> growth.value = g; shot("growth_" + (g * 100).toInt()) }
    }
}
