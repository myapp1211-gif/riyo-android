package com.riyo.app.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.riyo.app.MainActivity
import com.riyo.app.R
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.GlanceHealth
import com.riyo.app.domain.engine.GlanceSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.ZoneId

/*
 * Phase 4F — Riyo outside the app. Counts only, never content (they are visible on a home screen
 * and a lock screen). Nothing here silences, blocks or changes the phone.
 */

/** What the widget and the calm summary say. Internal for the Home / widget parity test. */
internal suspend fun summary(context: Context): GlanceSummary {
    val c = (context.applicationContext as RiyoApplication).container
    // S6 (owner, 26 Nov 2026): after a storage read failed, the widget and the calm summary say so and read nothing more from
    // storage: no count, no "All clear". W-1 with the existing line (true: capture is paused, S3); PROPOSED on this surface.
    if (c.storageProblem == null && c.reads.problem.value != null) return readFailureGlance()
    val prefs = c.settings.current()
    val now = System.currentTimeMillis()
    // Invariant 1 (A18): say "All clear" only when Riyo is fully observed now (observing, storage healthy, no open or 24 h hold-back gap).
    val health = c.storageProblem?.let { p -> com.riyo.app.domain.engine.GlanceHealth(false, com.riyo.app.storageWords(p.kind).first, "Riyo isn't reading notifications right now.") }
        ?: run {
            val state = com.riyo.app.domain.engine.Visibility.state(paused = !prefs.processingEnabled || prefs.captureLocked,
                accessGranted = com.riyo.app.service.NotificationAccess.isGranted(context),
                connected = RiyoNotificationListener.connected, lastAliveAt = RiyoNotificationListener.lastAliveAt, now = now, reconciling = RiyoNotificationListener.reconciling.value,
                disconnectedSince = RiyoNotificationListener.disconnectedSince)
            val gap = com.riyo.app.domain.engine.Visibility.holdBack(c.visibility.holdBackPeriods(now - 2 * 86_400_000L), now)
            com.riyo.app.domain.engine.GlanceHealth.of(state, gap, null)
        }
    val today = java.time.LocalDate.now()
    val birthdays = runCatching {
        com.riyo.app.domain.profile.BirthdayReminders.countTomorrow(c.profile.current()?.birth,
            c.people.moments().filter { it.kind == com.riyo.app.domain.people.MomentKind.BIRTHDAY }.map { it.month to it.day }, today)
    }.getOrDefault(0)
    // 0.57.4: Home's needs-you count and the glance counts come from the ONE shared snapshot the shade uses (same stamp, no second
    // compute; a miss is single-flight and decodes only the rows the bands can need).
    val snap = HomeSnapshot.get(context, maxAgeMs = ShadeCoalescer.MIN_GAP_MS).first
    // Phase 2 guard: a snapshot up to 5 minutes old must not say "All clear" once the stored inputs have moved (a new notification may need you).
    val moved = snap.glance.needYou == 0 && health.allClear && HomeSnapshot.changedSince(context, snap)
    return snap.glance.copy(health = calmGuard(health, snap.glance.needYou, moved), birthdaysTomorrow = birthdays)
}

/** S6: what the widget says after a storage read failed (no count is read, so none is shown; never "All clear"). PROPOSED placement. */
internal fun readFailureGlance(): GlanceSummary =
    GlanceSummary(0, 0, 0, 0, 0, com.riyo.app.domain.engine.GlanceHealth(false, com.riyo.app.storageReadWords().first, "Riyo isn't reading notifications right now."))

/** A calm health from a stale snapshot becomes the no-claim words; a count view and a blind-now action are never touched. */
internal fun calmGuard(health: GlanceHealth, needYou: Int, inputsChanged: Boolean): GlanceHealth =
    if (inputsChanged && needYou == 0 && health.allClear) GlanceHealth.NO_CLAIM else health

/**
 * 0.57.2 review fix: the widget and the calm summary count what needs you from the SAME set as Home, Dio and the shade (Home's
 * bands, [ShadeRefresher.awareness]), so "All clear" can never be said while Home or the shade list something. Everything else
 * on the glance (waiting, due today, held) keeps its own planner-based count.
 */
internal fun glanceFor(source: com.riyo.app.ui.dio.DioSource, health: GlanceHealth, @Suppress("UNUSED_PARAMETER") inputs: com.riyo.app.domain.engine.AttentionInputs): GlanceSummary =
    ShadeRefresher.computeFrom(source).glance.copy(health = health)

/** The home-screen widget: the sky's colour for the time of day, and what needs you. */
class RiyoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateWithin(context, goAsync()) { refreshing ->
            refreshing.real(manager, ids, summary(context))
            WidgetClock.scheduleNext(context)
        }
    }

    companion object {
        /**
         * OWNER-WIDGET-FIX-1015: how long a widget broadcast may wait for the database before it finishes anyway. Well under
         * Android's 10 s foreground-broadcast timeout, which also has to cover the process start-up before onUpdate.
         */
        internal const val BROADCAST_BOUND_MS = 3_000L
        /** After the bound: one more widget update a minute later, through the widget's own clock, if the data never came. */
        internal const val RETRY_AFTER_MS = 60_000L
        private val lock = Any()
        /** Real summaries shown so far (guarded by [lock]): the interim state never replaces one shown after an update began. */
        private var realRenders = 0L

        private fun renderReal(context: Context, manager: AppWidgetManager, ids: IntArray, s: GlanceSummary) =
            synchronized(lock) { render(context, manager, ids, s); realRenders++ }

        /** One update: [real] shows the summary; the interim state only if no real summary was shown since it began. */
        internal class Refreshing(private val context: Context) {
            private val before = synchronized(lock) { realRenders }
            fun real(manager: AppWidgetManager, ids: IntArray, s: GlanceSummary) = renderReal(context, manager, ids, s)
            fun interimIfNotShown(manager: AppWidgetManager, ids: IntArray) = synchronized(lock) {
                if (realRenders != before) return@synchronized
                renderInterim(context, manager, ids)
                WidgetClock.schedule(context, System.currentTimeMillis() + RETRY_AFTER_MS)
            }
        }

        /**
         * Runs [work] (which reads the database) off the broadcast path and finishes [pending] within [BROADCAST_BOUND_MS]
         * whatever the database does (on the phone, the first open after an upgrade: key unwrap, key derivation,
         * migration). If the work is not done by then, the widget says Riyo's existing "nothing confirmed" words (never a
         * count, never "All clear"), the broadcast finishes, and the work carries on and shows the real summary when it
         * arrives. When the database is ready, nothing changes: the real summary is shown, as before.
         */
        internal fun updateWithin(context: Context, pending: BroadcastReceiver.PendingResult?, work: suspend (Refreshing) -> Unit) {
            val scope = (context.applicationContext as RiyoApplication).container.appScope
            val refreshing = Refreshing(context)
            val job = scope.launch { work(refreshing) }
            scope.launch {
                try {
                    if (withTimeoutOrNull(BROADCAST_BOUND_MS) { job.join() } == null) {
                        val ids = ids(context)
                        if (ids.isNotEmpty()) refreshing.interimIfNotShown(AppWidgetManager.getInstance(context), ids)
                    }
                } finally { pending?.finish() }
            }
        }

        /** The interim state: [GlanceHealth.UNKNOWN]'s words (no count, no all-clear), the not-quiet dot. */
        internal fun renderInterim(context: Context, manager: AppWidgetManager, ids: IntArray) =
            render(context, manager, ids, GlanceHealth.UNKNOWN.title!!, GlanceHealth.UNKNOWN.line!!, quiet = false)

        internal fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, RiyoWidget::class.java))

        /** Re-render every Riyo widget (cheap no-op when there are none), then wait for the next time-only change. */
        suspend fun refresh(context: Context) {
            val ids = ids(context)
            if (ids.isEmpty()) { WidgetClock.cancel(context); return }
            val s = summary(context)
            renderReal(context, AppWidgetManager.getInstance(context), ids, s)
            WidgetClock.scheduleNext(context)
        }

        fun render(context: Context, manager: AppWidgetManager, ids: IntArray, s: GlanceSummary) = render(context, manager, ids, s.title, s.line, s.quiet)

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, title: String, line: String, quiet: Boolean) {
            val hour = LocalDateTime.now().hour
            val (bg, ink, muted) = when {
                hour < 5 || hour >= 20 -> Triple(R.drawable.widget_bg_night, 0xFFF3EBDD.toInt(), 0xFFBFCBC6.toInt())
                hour < 8 -> Triple(R.drawable.widget_bg_dawn, 0xFF1B2628.toInt(), 0xFF535E5F.toInt())
                hour < 17 -> Triple(R.drawable.widget_bg_day, 0xFF1B2628.toInt(), 0xFF535E5F.toInt())
                else -> Triple(R.drawable.widget_bg_dusk, 0xFF1B2628.toInt(), 0xFF535E5F.toInt())
            }
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            ids.forEach { id ->
                val v = RemoteViews(context.packageName, R.layout.riyo_widget).apply {
                    setInt(R.id.widget_root, "setBackgroundResource", bg)
                    setTextViewText(R.id.widget_title, title)
                    setTextViewText(R.id.widget_line, line)
                    setTextColor(R.id.widget_title, ink)
                    setTextColor(R.id.widget_line, muted)
                    setTextColor(R.id.widget_brand, muted)
                    setInt(R.id.widget_dot, "setColorFilter", if (quiet) 0xFF74D0CC.toInt() else 0xFFF5A451.toInt())
                    setOnClickPendingIntent(R.id.widget_root, open)
                }
                manager.updateAppWidget(id, v)
            }
        }
    }
}

/**
 * The widget's clock: one inexact alarm at the next instant Attention can change by time alone ([AttentionClock]), so
 * the widget does not keep showing what Home has already moved on from. Not a wake-up (a widget is only seen on an awake
 * phone), one fixed request so a new schedule replaces the old one, and none at all without a widget. Alarms do not
 * survive a reboot; Android's first widget update after boot schedules it again. The periodic update stays the fallback.
 */
object WidgetClock {
    private const val REQUEST = 4408
    private const val WINDOW = 5 * 60_000L

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, WidgetClockReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java)?.cancel(intent(context)) }

    /** Replace the schedule with one alarm at [at], or none when [at] is null or there is no widget. */
    fun schedule(context: Context, at: Long?) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        if (at == null || RiyoWidget.ids(context).isEmpty()) return
        am.setWindow(AlarmManager.RTC, at, WINDOW, intent(context))
    }

    suspend fun scheduleNext(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        val next = com.riyo.app.domain.engine.AttentionClock.nextChange(c.repository.observeAll().first(),
            c.repository.observeReminders().first().values, now, ZoneId.systemDefault())
        schedule(context, next)
    }
}

class WidgetClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The same bound as the widget's own update (OWNER-WIDGET-FIX-1015).
        RiyoWidget.updateWithin(context, goAsync()) { refreshing ->
            val ids = RiyoWidget.ids(context)
            if (ids.isEmpty()) { WidgetClock.cancel(context); return@updateWithin }
            refreshing.real(AppWidgetManager.getInstance(context), ids, summary(context))
            WidgetClock.scheduleNext(context)
        }
    }
}

/** The calm summary: at most twice a day, only when there is something to say, silent. */
object Digest {
    const val CHANNEL = "riyo_calm_summary_v2"
    private const val NOTIFICATION_ID = 4401
    private const val REQUEST = 4402

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, DigestReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** The next of [hours] after now, as epoch millis. */
    fun nextTime(hours: List<Int>, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (hours.isEmpty()) return null
        val today = now.toLocalDate()
        val candidates = hours.sorted().flatMap { h -> listOf(today.atTime(h, 0), today.plusDays(1).atTime(h, 0)) }
        return candidates.filter { it.isAfter(now) }.minOrNull()?.atZone(zone)?.toInstant()?.toEpochMilli()
    }

    /** Schedule (inexact, within 15 minutes; no exact-alarm permission) or cancel. */
    fun schedule(context: Context, enabled: Boolean, hours: List<Int>) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        if (!enabled) return
        val at = nextTime(hours) ?: return
        am.setWindow(AlarmManager.RTC, at, 15 * 60_000L, intent(context))
    }

    fun canPost(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun post(context: Context, s: GlanceSummary) {
        if (!canPost(context) || !s.worthSaying) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Calm summary", NotificationManager.IMPORTANCE_LOW).apply {
            description = "What needs you, at the times you chose. Counts only, never message text."
            setShowBadge(false)
        })
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle(s.title)
            .setContentText(s.line)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)       // counts only: safe on the lock screen
            .build()
        nm.notify(NOTIFICATION_ID, n)
    }
}

class DigestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as RiyoApplication
        app.container.appScope.launch {
            try {
                val prefs = app.container.settings.current()
                if (prefs.digestEnabled) {
                    Digest.post(context, summary(context))
                    Digest.schedule(context, true, prefs.digestHours)
                }
            } finally { pending.finish() }
        }
    }
}

/**
 * Phase 5A: "Remind me at 6 PM" now reaches the user. One alarm for the next due reminder; when it
 * fires, each due reminder becomes one Riyo notification that names the source (masked) and the kind
 * of thing, never the message text. Snoozes stay quiet: they only bring the item back into Riyo.
 */
object ReminderAlerts {
    const val CHANNEL = "riyo_reminders_v2"
    private const val REQUEST = 4403
    private const val LATE_LIMIT = 6 * 3_600_000L

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(context: Context, reminders: Collection<com.riyo.app.domain.model.Reminder>, now: Long = System.currentTimeMillis()) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        val next = reminders.filter { it.kind == com.riyo.app.domain.model.ReminderKind.REMIND && it.remindAt > now }.minOfOrNull { it.remindAt } ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, next, 5 * 60_000L, intent(context))
    }

    /** What the reminder says: who or what, from where. Never the message. */
    fun line(n: com.riyo.app.domain.model.RiyoNotification): String = when {
        n.conversation != null && n.event?.type?.isFinancial != true -> "${com.riyo.app.domain.engine.PrivacyPresentationPolicy.identity(n, hide = false)} · ${n.appName}"
        n.event != null -> "${n.event.type.label} · ${n.appName}"
        else -> n.appName
    }

    suspend fun fire(context: Context) {
        val c = (context.applicationContext as RiyoApplication).container
        val now = System.currentTimeMillis()
        val reminders = c.repository.observeReminders().first().values
        val seen = c.settings.current().noticedDeclined
        val due = reminders.filter {
            it.kind == com.riyo.app.domain.model.ReminderKind.REMIND && it.remindAt <= now && now - it.remindAt <= LATE_LIMIT && "rem:${it.id}" !in seen
        }
        if (due.isNotEmpty() && Digest.canPost(context)) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders you set", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Only the reminders you asked for. Names the source, never the message."
                setShowBadge(false)
            })
            due.forEach { r ->
                val n = c.repository.get(r.notificationId) ?: return@forEach
                // Contract v4 Decision 2: a tap or swipe on the original never ends it, so the reminder you set still comes.
                val open = PendingIntent.getActivity(context, r.id.toInt(), Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                nm?.notify(5000 + (r.id % 1000).toInt(), NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_tile_mode)
                    .setContentTitle("You asked to be reminded")
                    .setContentText(line(n))
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_tile_mode)
                        .setContentTitle("Riyo reminder").build())
                    .build())
            }
        }
        if (due.isNotEmpty()) PilotLog.event("reminder_alert", due.size.toString())
        due.forEach { c.settings.declineNoticed("rem:${it.id}") }
        schedule(context, reminders, now)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as RiyoApplication
        app.container.appScope.launch { try { ReminderAlerts.fire(context) } finally { pending.finish() } }
    }
}

/**
 * Phase 5C: "Plan Focus for my calm stretch." One alarm at the stretch's start; the notification has a
 * "Start Focus" button, so Focus begins only when the user taps it.
 */
object FocusNudge {
    private const val REQUEST = 4404
    private const val NOTIFICATION_ID = 4405
    const val ACTION_START = "com.riyo.app.START_FOCUS"

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, FocusNudgeReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(context: Context, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, intent(context))
    }

    fun post(context: Context) {
        if (!Digest.canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(ReminderAlerts.CHANNEL, "Reminders you set", NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(false) })
        val start = PendingIntent.getBroadcast(context, REQUEST + 1, Intent(context, FocusNudgeReceiver::class.java).setAction(ACTION_START),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(context, REQUEST + 2, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(NOTIFICATION_ID, NotificationCompat.Builder(context, ReminderAlerts.CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_mode)
            .setContentTitle("Your calm stretch is starting")
            .setContentText("You planned to protect it. Start Focus?")
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Start Focus", start)
            .build())
    }

    fun cancelPosted(context: Context) { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
    fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java)?.cancel(intent(context)) }
}

class FocusNudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as RiyoApplication
        app.container.appScope.launch {
            try {
                if (intent.action == FocusNudge.ACTION_START) {
                    app.container.settings.setMode(com.riyo.app.domain.model.AttentionMode.FOCUS)
                    FocusNudge.cancelPosted(context)
                } else FocusNudge.post(context)
            } finally { pending.finish() }
        }
    }
}

/**
 * Life 4A: a moment you asked Riyo to remember reaches you once, at 9:00 on the day. The lock screen
 * shows only "A moment worth remembering"; the name appears once the phone is unlocked. One alarm;
 * nothing runs in between.
 */
object MomentAlerts {
    const val CHANNEL = "riyo_moments_v2"
    private const val REQUEST = 4406

    private fun intent(context: Context) = PendingIntent.getBroadcast(context, REQUEST, Intent(context, MomentAlertReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    suspend fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        val c = (context.applicationContext as RiyoApplication).container
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        val s = c.settings.current()
        if (!s.momentAlerts) return
        val next = com.riyo.app.domain.people.LifeMoments.nextAlertAt(c.people.people(), c.people.moments(), now, java.time.ZoneId.systemDefault(), s.noticedDeclined) ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, maxOf(next, now + 30_000L), 10 * 60_000L, intent(context))
    }

    fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java)?.cancel(intent(context)) }

    suspend fun fire(context: Context) {
        val c = (context.applicationContext as RiyoApplication).container
        val now = System.currentTimeMillis()
        val s = c.settings.current()
        val due = if (!s.momentAlerts) emptyList() else
            com.riyo.app.domain.people.LifeMoments.alertsDue(c.people.people(), c.people.moments(), now, java.time.ZoneId.systemDefault(), s.noticedDeclined)
        if (due.isNotEmpty() && Digest.canPost(context)) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Moments you remembered", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Birthdays, anniversaries and other days you asked Riyo to remember. Once, on the day."
                setShowBadge(false)
            })
            due.forEach { v ->
                val words = com.riyo.app.domain.people.LifeMoments.alert(v)
                val open = PendingIntent.getActivity(context, REQUEST + v.moment.id.toInt() % 1000, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                nm?.notify(6000 + (v.moment.id % 1000).toInt(), NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_tile_mode)
                    .setContentTitle(words.title)
                    .setContentText(words.text)
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_tile_mode)
                        .setContentTitle(words.publicTitle).build())
                    .build())
            }
        }
        if (due.isNotEmpty()) PilotLog.event("moment_alert", due.size.toString())
        due.forEach { c.settings.declineNoticed(com.riyo.app.domain.people.LifeMoments.alertKey(it.moment, it.date)) }
        schedule(context, now + 60_000L)
    }
}

class MomentAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as RiyoApplication
        app.container.appScope.launch { try { MomentAlerts.fire(context) } finally { pending.finish() } }
    }
}

/**
 * Contract v4 (Decision 1, invariant 9): no launcher badges and no counts. Android can't turn badges off on an existing
 * channel, so the pre-v4 channels are deleted at start and replaced by badge-off ones.
 */
object RiyoChannels {
    private val RETIRED = listOf("riyo_calm_summary", "riyo_reminders", "riyo_moments") + RelayPoster.RETIRED
    fun retireOld(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        RETIRED.forEach { runCatching { nm.deleteNotificationChannel(it) } }
    }
}
