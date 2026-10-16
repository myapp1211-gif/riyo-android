package com.riyo.app.service

/**
 * MC-5 rehearsal D3 (FABLE-REHEARSAL-0416): after `install -r`, Android kept two bindings to the listener and delivered every
 * post twice, so every decision ran (and was logged) twice. A post is identified by its key and Android's post time (a new
 * post or an update always gets a new post time); the same pair delivered again within [WINDOW_MS] is the duplicate delivery.
 * In memory only: keys and times, never content; bounded to [MAX] entries.
 */
internal object LiveDeliveries {
    const val WINDOW_MS = 10_000L
    private const val MAX = 256
    private val seen = object : LinkedHashMap<String, LongArray>(64, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LongArray>?) = size > MAX
    }
    @Volatile private var reported = false

    /** True for the first delivery of ([key], [postTime]); false for the same post delivered again within [WINDOW_MS]. */
    @Synchronized fun first(key: String, postTime: Long, now: Long): Boolean {
        val prev = seen[key]
        if (prev != null && prev[0] == postTime && now - prev[1] in 0..WINDOW_MS) return false
        seen[key] = longArrayOf(postTime, now)
        return true
    }

    /** True once per connection: the first duplicate since [connected] is reported, later ones are not (log de-duplication). */
    @Synchronized fun reportOnce(): Boolean = (!reported).also { reported = true }

    /** A (re)connection: duplicates are reported again once. */
    @Synchronized fun connected() { reported = false }

    /** Tests only. */
    @Synchronized fun clearForTests() { seen.clear(); reported = false }
}
