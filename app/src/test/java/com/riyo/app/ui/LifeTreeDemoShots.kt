package com.riyo.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.riyo.app.domain.life.DemoWeeks
import com.riyo.app.domain.life.LifeTreeRenderer
import com.riyo.app.domain.life.SunVisual
import com.riyo.app.ui.life.LifeTreeCanvas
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

/** Opt-in visual QA (-PriyoScreens=true): the Life Tree canvas for the four SYNTHETIC demo weeks, day and night. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h700dp-xxhdpi")
class LifeTreeDemoShots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun demoTrees() {
        Assume.assumeTrue(System.getProperty("riyo.screens") == "true")
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        val zone = ZoneId.of("Asia/Kolkata"); val end = LocalDate.of(2026, 9, 30)
        val kind = androidx.compose.runtime.mutableStateOf(DemoWeeks.Kind.RESTORATIVE)
        val hour = androidx.compose.runtime.mutableStateOf(10f)
        // The early tree (few days measured, close to usual): it must read as alive, not empty.
        val early = androidx.compose.runtime.mutableStateOf(false)
        val keep = { d: LocalDate, t: com.riyo.app.domain.lio.ExperienceType, id: Long -> com.riyo.app.domain.lio.LioMemory(id = id,
            start = d.atTime(18, 0).atZone(zone).toInstant().toEpochMilli(), end = d.atTime(19, 0).atZone(zone).toInstant().toEpochMilli(),
            placeKey = null, placeLabel = null, experienceType = t, category = null, evidenceSummary = "", confirmationSource = com.riyo.app.domain.lio.ConfirmationSource.MANUAL) }
        val memories = listOf(keep(end, com.riyo.app.domain.lio.ExperienceType.SOCIAL, 1), keep(end.minusDays(3), com.riyo.app.domain.lio.ExperienceType.WORKOUT, 2),
            keep(end.minusDays(9), com.riyo.app.domain.lio.ExperienceType.OUTDOOR, 3), keep(end.minusDays(12), com.riyo.app.domain.lio.ExperienceType.MEETING, 4))
        compose.setContent {
            RiyoTheme(dark = false) {
                val k = kind.value
                val rs = DemoWeeks.states(k, end, zone)
                val sun = if (hour.value < 12) SunVisual(35.0, 110.0, null, null, true, hour.value) else SunVisual(-20.0, 300.0, null, null, true, hour.value)
                val last = if (early.value) rs.last().copy(state = rs.last().state.copy(growth = 0.22f, mood = com.riyo.app.domain.life.LifeMood.CALM), patterns = emptyList()) else rs.last()
                val m = LifeTreeRenderer.model(last.state, rs.map { it.state }.takeLast(if (early.value) 5 else 99), DemoWeeks.days(k, end, zone), last.sentence.text, 20261001L, sun)
                val lights = com.riyo.app.domain.life.TrioView.lights(com.riyo.app.domain.life.LifeZoom.MONTH, end, zone, memories)
                LifeTreeCanvas(m, Modifier.fillMaxSize(), mood = com.riyo.app.domain.life.TrioView.mood(last), lights = lights)
            }
        }
        DemoWeeks.Kind.entries.forEach { k ->
            listOf(10f to "day", 21.5f to "night").forEach { (h, label) ->
                kind.value = k; hour.value = h
                compose.waitForIdle()
                val root = compose.activity.window.decorView
                val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(android.graphics.Canvas(bmp))
                val dir = File("build/riyo-screens").apply { mkdirs() }
                File(dir, "tree_${k.name.lowercase()}_$label.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        early.value = true; kind.value = DemoWeeks.Kind.RESTORATIVE
        listOf(10f to "day", 21.5f to "night").forEach { (h, label) ->
            hour.value = h; compose.waitForIdle()
            val root = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bmp))
            File(File("build/riyo-screens").apply { mkdirs() }, "tree_early_steady_$label.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
