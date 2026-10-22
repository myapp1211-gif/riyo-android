package com.riyo.app.data.repository

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.riyo.app.AppContainer
import com.riyo.app.BuildConfigInfo
import com.riyo.app.domain.engine.LearningCounts
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.pilot.PilotReport
import com.riyo.app.service.NotificationAccess
import com.riyo.app.service.PilotLog
import com.riyo.app.service.PilotUsage
import com.riyo.app.service.RiyoNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * DEBUG builds only (src/tools); release has an inert stub of the same name.
 * Assembles the pilot report on the phone (counts only; see [PilotReport]) and hands it to the share
 * sheet. Nothing is sent by Riyo: the tester looks at it and shares it themselves.
 */
class PilotReporter(private val context: Context, private val c: AppContainer) {
    suspend fun build(now: Long = System.currentTimeMillis()): Map<String, Any?> = withContext(Dispatchers.Default) {
        val zone = ZoneId.systemDefault()
        val s = c.settings.current()
        val all = c.repository.observeAll().first().filter { !it.isDemo }
        val stats = c.repository.observeStats(30).first()
        val rules = c.repository.observeRules().first()
        val learning = LearningCounts.of(rules, c.repository.observeLearningRows().first())
        fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        val power = context.getSystemService(android.os.PowerManager::class.java)
        val installedAt = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }.getOrNull()
        PilotReport.build(PilotReport.Inputs(
            meta = PilotReport.Meta(BuildConfigInfo.VERSION, BuildConfigInfo.VERSION_CODE, c.settings.pilotId(), s.pilotName,
                Build.MANUFACTURER ?: "", Build.MODEL ?: "", Build.VERSION.SDK_INT, installedAt, now, zone),
            permissions = mapOf(
                "notificationAccess" to NotificationAccess.isGranted(context),
                "usageAccess" to AndroidUsageSource(context).hasAccess(),
                "postNotifications" to (Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)),
                "contacts" to granted(Manifest.permission.READ_CONTACTS),
                "activityRecognition" to (Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACTIVITY_RECOGNITION)),
                "approximateLocation" to granted(Manifest.permission.ACCESS_COARSE_LOCATION),
                "batteryUnrestricted" to (power?.isIgnoringBatteryOptimizations(context.packageName) == true),
            ),
            settings = mapOf(
                "processing" to s.processingEnabled, "retentionDays" to s.retentionDays, "mode" to s.mode.mode.name,
                "behaviourMeasurement" to s.behaviour.enabled, "useContacts" to s.useContacts, "calmSummary" to s.digestEnabled,
                "flowGuard" to s.flowGuard, "momentReminders" to s.momentAlerts, "steps" to s.stepsEnabled, "lio" to s.lioEnabled, "lioCalendar" to s.lioCalendar,
                "placeSet" to (s.lifeLat != null), "encrypted" to (c.storageProblem == null), "storageState" to (c.storageProblem?.kind?.name ?: "OK"), "theme" to s.themeMode,
            ),
            // Home's inputs (reminders and snoozes, "Same bill?" answers, KNOWN), so the report counts what Home plans.
            attention = ValidationMetrics.compute(all, stats, now, zone, s.mode, learning,
                inputs = com.riyo.app.domain.engine.AttentionInputs.of(all, now, s, c.repository.observeReminders().first(), rules)),
            rules = rules,
            sourceDays = c.ledger.observeSourceDays(31).first(),
            usage = c.behaviour.observeDays(31).first(),
            life = runCatching { c.life.days() }.getOrDefault(emptyList()),
            captured = stats.associate { it.day to it.captured },
            people = c.people.people().size,
            moments = c.people.moments().size,
            listenerConnected = RiyoNotificationListener.connected,
            lastCapturedAt = all.maxOfOrNull { it.postedAt },
            events = PilotLog.read().map { PilotReport.Event(it.at, it.kind, it.detail) },
            riyoUsage = PilotUsage.snapshot(),
            lio = runCatching { c.lio.counts() }.getOrDefault(emptyMap()),
        ))
    }

    suspend fun text(): String = PilotReport.json(build())

    /** Writes the report to app cache and opens the share sheet (WhatsApp, email, Drive...). */
    suspend fun share(): Boolean {
        val json = text()
        val s = c.settings.current()
        val file = withContext(Dispatchers.IO) {
            File(context.cacheDir, "pilot").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                .let { File(it, PilotReport.fileName(s.pilotName, c.settings.pilotId(), LocalDate.now())) }
                .apply { writeText(json) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Riyo pilot report").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return runCatching {
            context.startActivity(Intent.createChooser(send, "Share Riyo pilot report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
