package com.riyo.app.service

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.riyo.app.ui.design.ValleyState
import com.riyo.app.ui.design.renderValley
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * The Valley as a live wallpaper (launch pick: the Shore wallpaper, drawn with the approved Home visual, the Valley, as contract
 * v1.6 #25 says). It shows the approved scene for the local time of day (sunrise, afternoon, night) and nothing else: no boats,
 * no tide, no counts, nothing about you. It reads only the clock: no Riyo data, no storage, no network, no sensors.
 *
 * It is drawn once per size and scene into a bitmap and redrawn only when the scene changes (at 05:00, 08:00 and 20:00) or the
 * surface changes; nothing animates, so it costs no battery while the screen is on. You choose it yourself in Android's
 * wallpaper picker, opened from Settings; Riyo never sets a wallpaper.
 */
class ValleyWallpaper : WallpaperService() {

    override fun onCreateEngine(): Engine = ValleyEngine()

    private inner class ValleyEngine : Engine() {
        private val main = Handler(Looper.getMainLooper())
        private var width = 0
        private var height = 0
        private var xOffset = 0.5f
        private var cached: Bitmap? = null
        private var cachedFor: Triple<ValleyState, Int, Int>? = null
        private val redraw = Runnable { draw(); scheduleNext() }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            width = w; height = h
            draw()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            main.removeCallbacks(redraw)
            if (visible) { draw(); scheduleNext() }
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xStep: Float, yStep: Float, xPixels: Int, yPixels: Int) {
            if (xOffset != this.xOffset) { this.xOffset = xOffset; draw() }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            main.removeCallbacks(redraw)
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            main.removeCallbacks(redraw)
            cached?.recycle(); cached = null
            super.onDestroy()
        }

        private fun scheduleNext() {
            main.removeCallbacks(redraw)
            main.postDelayed(redraw, ValleyWallpaperClock.millisToNextChange(Calendar.getInstance()))
        }

        private fun draw() {
            if (width <= 0 || height <= 0) return
            val state = ValleyWallpaperClock.stateNow(Calendar.getInstance())
            // The approved composition is 390 x 610; it is drawn at the screen's height and centred (the sides are cropped).
            val bw = (height * ValleyWallpaperClock.ASPECT).roundToInt().coerceAtLeast(width)
            val key = Triple(state, bw, height)
            val bmp = cached?.takeIf { cachedFor == key } ?: runCatching { renderValley(state, bw, height) }.getOrNull()?.also {
                cached?.recycle(); cached = it; cachedFor = key
            } ?: return
            val canvas = runCatching { surfaceHolder.lockCanvas() }.getOrNull() ?: return
            try {
                canvas.drawBitmap(bmp, -(bw - width) * xOffset, 0f, null)
            } finally {
                runCatching { surfaceHolder.unlockCanvasAndPost(canvas) }
            }
        }
    }
}

/** The wallpaper's clock: which scene, and when it next changes. Pure, so it is tested without a phone. */
object ValleyWallpaperClock {
    /** The approved reference's width : height. */
    const val ASPECT = 390f / 610f
    /** The hours the scene changes (DayPart: DAWN from 5, DAY from 8, NIGHT from 20; dusk keeps the afternoon). */
    val CHANGES = listOf(5, 8, 20)

    fun stateNow(now: Calendar): ValleyState = ValleyState.of(now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60f)

    /** Milliseconds to the next scene change, at least one second. */
    fun millisToNextChange(now: Calendar): Long {
        val next = now.clone() as Calendar
        next.set(Calendar.MINUTE, 0); next.set(Calendar.SECOND, 0); next.set(Calendar.MILLISECOND, 0)
        val h = now.get(Calendar.HOUR_OF_DAY)
        val nextHour = CHANGES.firstOrNull { it > h }
        if (nextHour != null) next.set(Calendar.HOUR_OF_DAY, nextHour) else { next.add(Calendar.DAY_OF_YEAR, 1); next.set(Calendar.HOUR_OF_DAY, CHANGES.first()) }
        return (next.timeInMillis - now.timeInMillis).coerceAtLeast(1_000L)
    }
}

/** The Settings card's words. DRAFT, not yet approved by name. */
object ValleyWallpaperWords {
    const val TITLE = "The Valley as your wallpaper"
    const val BODY = "Riyo's valley on your home and lock screens: sunrise, afternoon or night, by the time of day. It shows nothing else, " +
        "nothing about you, and changes only three times a day."
    const val SET = "Choose it as your wallpaper"
    const val NOT_ON_THIS_PHONE = "This phone doesn't offer live wallpapers."

    /** Opens Android's own wallpaper picker on the Valley; the user sets it there. False when this phone has no such picker. */
    fun openPicker(context: android.content.Context): Boolean {
        val direct = android.content.Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, android.content.ComponentName(context, ValleyWallpaper::class.java))
        val chooser = android.content.Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
        return listOf(direct, chooser).any { i -> runCatching { context.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }
}
