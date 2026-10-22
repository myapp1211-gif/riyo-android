package com.riyo.app.service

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
