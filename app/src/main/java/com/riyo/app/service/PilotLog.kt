package com.riyo.app.service

import android.content.Context
import com.riyo.app.domain.pilot.PilotReport
import java.io.File

/**
 * The on-phone health log for the pilot: app starts, listener connects/disconnects, alerts posted, and
 * crashes (exception types and Riyo's own code locations only; never exception messages, which can
 * carry data). A small file in app-private storage, capped; it leaves the phone only inside a pilot
 * report the tester chooses to share.
 */
object PilotLog {
    private const val MAX_LINES = 400
    @Volatile private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "pilot/health.log").apply { parentFile?.mkdirs() }
        prune()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { write("crash", PilotReport.crashWhere(e)) }
            previous?.uncaughtException(thread, e)
        }
        event("app_start")
    }

    fun event(kind: String, detail: String = "") = runCatching { write(kind, detail) }

    @Synchronized private fun write(kind: String, detail: String) {
        val f = file ?: return
        f.appendText("${System.currentTimeMillis()}\t$kind\t${detail.replace('\t', ' ').replace('\n', ' ')}\n")
        if (f.length() > 64_000) f.writeText(f.readLines().takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
    }

    fun read(): List<PilotReport.Event> = runCatching {
        file?.takeIf { it.exists() }?.readLines()?.mapNotNull { line ->
            val p = line.split('\t')
            p.getOrNull(0)?.toLongOrNull()?.let { PilotReport.Event(it, p.getOrElse(1) { "" }, p.getOrElse(2) { "" }) }
        }.orEmpty()
    }.getOrDefault(emptyList())

    /** Decision 5: diagnostics are a 30-day rolling, size-capped, content-free log. */
    @Synchronized fun prune(now: Long = System.currentTimeMillis()) = runCatching {
        val f = file?.takeIf { it.exists() } ?: return@runCatching
        val keep = f.readLines().filter { l -> l.substringBefore(TAB).toLongOrNull()?.let { now - it <= RETENTION_MS } == true }.takeLast(MAX_LINES)
        f.writeText(if (keep.isEmpty()) "" else keep.joinToString(NL, postfix = NL))
    }
    private const val TAB = '\t'
    private const val NL = "\n"
    const val RETENTION_MS = 30L * 86_400_000L

    @Synchronized fun clear() { runCatching { file?.writeText("") } }
}

/**
 * Pilot: how Riyo itself is used, per day: opens, minutes in the foreground, and screen visits by
 * route name ("home", "people", "space/{key}": the route pattern, never its arguments or content).
 * A small app-private file; it leaves the phone only inside a report the tester shares.
 */
object PilotUsage {
    private var file: java.io.File? = null
    /** day → key → count ("opens", "foregroundSec", "screen:home"...). */
    private val days = sortedMapOf<String, MutableMap<String, Long>>()
    private var since: Long = 0

    @Synchronized fun init(context: android.content.Context) {
        if (file != null) return
        file = java.io.File(context.filesDir, "pilot/usage.tsv").apply { parentFile?.mkdirs() }
        runCatching {
            file?.takeIf { it.exists() }?.readLines()?.forEach { line ->
                val p = line.split('\t')
                if (p.size == 3) days.getOrPut(p[0]) { mutableMapOf() }[p[1]] = p[2].toLongOrNull() ?: 0
            }
        }
        // Decision 5: diagnostics are a 30-day rolling log.
        val from = java.time.LocalDate.now().minusDays(29).toString()
        days.keys.filter { it < from }.forEach { days.remove(it) }
    }

    private fun today() = java.time.LocalDate.now().toString()

    @Synchronized fun add(key: String, by: Long = 1) {
        val d = days.getOrPut(today()) { mutableMapOf() }
        d[key] = (d[key] ?: 0) + by
        while (days.size > 30) days.remove(days.firstKey())
        save()
    }

    /** Riyo came to the foreground / left it. */
    @Synchronized fun started() { since = System.currentTimeMillis(); add("opens") }
    @Synchronized fun stopped() {
        if (since == 0L) return
        val sec = ((System.currentTimeMillis() - since) / 1000).coerceIn(0, 6 * 3600)
        since = 0
        add("foregroundSec", sec)
    }

    /** A route pattern only (e.g. "notification/{id}"), so no argument or content is ever recorded. */
    fun screen(route: String?) { if (!route.isNullOrBlank()) add("screen:" + route.take(40)) }

    @Synchronized fun snapshot(): Map<String, Map<String, Long>> = days.mapValues { it.value.toMap() }

    private fun save() = runCatching {
        file?.writeText(days.entries.joinToString("\n") { (d, m) -> m.entries.joinToString("\n") { (k, v) -> "$d\t$k\t$v" } })
    }

    @Synchronized fun clear() { days.clear(); runCatching { file?.writeText("") } }
}
