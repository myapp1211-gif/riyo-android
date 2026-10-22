package com.riyo.app.service

import android.content.Context
import java.io.File

/**
 * Riyo's content-free health log (`files/pilot/health.log`): app starts, listener connects/disconnects, alerts posted and
 * similar events, kind plus a short detail, never content. A small file in app-private storage, 30-day rolling, capped.
 * It stays in EVERY build (Phase 2 reads it for post-checks). The name is historical: the pilot REPORT, usage log, install
 * id and the crash hook are the debug-only parts (src/tools); this is not. The crash hook ([PilotCrashHook]) writes a
 * "crash" line here in debug builds only.
 */
object PilotLog {
    private const val MAX_LINES = 400
    @Volatile private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "pilot/health.log").apply { parentFile?.mkdirs() }
        prune()
        event("app_start")
    }

    fun event(kind: String, detail: String = "") = runCatching { write(kind, detail) }

    @Synchronized private fun write(kind: String, detail: String) {
        val f = file ?: return
        f.appendText("${System.currentTimeMillis()}\t$kind\t${detail.replace('\t', ' ').replace('\n', ' ')}\n")
        if (f.length() > 64_000) f.writeText(f.readLines().takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
    }

    /** One line from the log: what happened, never content. */
    data class Event(val at: Long, val kind: String, val detail: String = "")

    fun read(): List<Event> = runCatching {
        file?.takeIf { it.exists() }?.readLines()?.mapNotNull { line ->
            val p = line.split('\t')
            p.getOrNull(0)?.toLongOrNull()?.let { Event(it, p.getOrElse(1) { "" }, p.getOrElse(2) { "" }) }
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
