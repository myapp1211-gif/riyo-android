package com.riyo.app.service

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.riyo.app.RiyoApplication
import kotlinx.coroutines.launch

/*
 * Life Tree's OPTIONAL sensors. Both are off until the user taps, both stay on the phone.
 * - Steps: Android's on-device step counter (no Google services, no internet), counted per hour.
 *   It counts only while the phone is carried; the Body branch says so.
 * - Place: one coarse location, rounded to 0.1° (≈ 10 km), only to compute sunrise and sunset.
 */
object StepTracker {
    private var listener: SensorEventListener? = null

    fun permitted(context: Context): Boolean = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    fun available(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** Start or stop counting to match the user's choice and the permission. */
    fun update(context: Context, enabled: Boolean) {
        val sm = context.getSystemService(SensorManager::class.java) ?: return
        if (!enabled || !permitted(context)) { listener?.let { sm.unregisterListener(it) }; listener = null; return }
        if (listener != null) return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        val app = context.applicationContext as RiyoApplication
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val total = e.values.firstOrNull()?.toLong() ?: return
                app.container.appScope.launch {
                    val last = app.container.settings.current().lastStepCount
                    // First reading sets the baseline; after a reboot the counter restarts from 0.
                    val delta = when { last < 0 -> 0L; total < last -> total; else -> total - last }
                    app.container.settings.setLastStepCount(total)
                    if (delta in 1..50_000) app.container.life.addSteps(System.currentTimeMillis(), delta.toInt())
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        // Batched (up to 10 minutes) so the phone isn't woken for every step.
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL, 10 * 60 * 1_000_000)
        listener = l
    }
}

object PlaceFinder {
    fun permitted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** The freshest last-known coarse position, or null. Never requests continuous updates. Permission is checked first ([permitted]). */
    @android.annotation.SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Pair<Double, Double>? {
        if (!permitted(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return runCatching {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }?.let { it.latitude to it.longitude }
        }.getOrNull()
    }
}
