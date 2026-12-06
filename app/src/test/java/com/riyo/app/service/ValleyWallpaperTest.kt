package com.riyo.app.service

import com.riyo.app.ui.design.ValleyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/** Launch pick: the Valley wallpaper follows the clock only, changes three times a day, and reads nothing about you. */
class ValleyWallpaperTest {
    private fun at(h: Int, m: Int = 0) = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
        clear(); set(2026, Calendar.DECEMBER, 6, h, m, 0)
    }

    @Test fun theSceneIsHomesOwn_byTheHour() {
        assertEquals(ValleyState.NIGHT, ValleyWallpaperClock.stateNow(at(4, 59)))
        assertEquals(ValleyState.SUNRISE, ValleyWallpaperClock.stateNow(at(5)))
        assertEquals(ValleyState.AFTERNOON, ValleyWallpaperClock.stateNow(at(8)))
        assertEquals(ValleyState.AFTERNOON, ValleyWallpaperClock.stateNow(at(19, 59)))
        assertEquals(ValleyState.NIGHT, ValleyWallpaperClock.stateNow(at(20)))
    }

    @Test fun itWakesOnlyAtTheNextChange() {
        assertEquals(30 * 60_000L, ValleyWallpaperClock.millisToNextChange(at(4, 30)))
        assertEquals(3 * 3_600_000L, ValleyWallpaperClock.millisToNextChange(at(5)))
        assertEquals(9 * 3_600_000L, ValleyWallpaperClock.millisToNextChange(at(20)))   // to 05:00 tomorrow
        assertEquals(5 * 3_600_000L + 30 * 60_000L, ValleyWallpaperClock.millisToNextChange(at(23, 30)))
    }

    @Test fun itReadsNothingButTheClock() {
        val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val code = root.resolve("service/ValleyWallpaper.kt").readText().replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
            .lines().joinToString("\n") { it.substringBefore("//") }
        listOf("container", "RiyoApplication", "repository", "settings", "database", "SharedPreferences", "SensorManager", "Location",
            "boats", "tide", "WallpaperManager.getInstance", "setBitmap", "setResource").forEach {
            assertFalse("the wallpaper uses $it", code.contains(it))
        }
        assertTrue(code.contains("renderValley(state, bw, height)"))
    }
}
