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
        compose.setContent {
            RiyoTheme(dark = false) {
                val k = kind.value
                val rs = DemoWeeks.states(k, end, zone)
                val sun = if (hour.value < 12) SunVisual(35.0, 110.0, null, null, true, hour.value) else SunVisual(-20.0, 300.0, null, null, true, hour.value)
                val m = LifeTreeRenderer.model(rs.last().state, rs.map { it.state }, DemoWeeks.days(k, end, zone), rs.last().sentence.text, 20261001L, sun)
                LifeTreeCanvas(m, Modifier.fillMaxSize())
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
    }
}
