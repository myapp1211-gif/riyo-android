package com.riyo.app.service

/**
 * MC-5 rehearsal D3 (FABLE-REHEARSAL-0416): after `install -r`, Android kept two bindings to the listener and delivered every
 * post twice, so every decision ran (and was logged) twice. A post is identified by its key and Android's post time (a new
 * post or an update always gets a new post time); the same pair delivered again within [WINDOW_MS] is the duplicate delivery.
 * In memory only: keys, times and a content-free [fingerprint], never content; bounded to [MAX] entries.
 */
internal object LiveDeliveries {
    const val WINDOW_MS = 10_000L
    private const val MAX = 256
    /** Per key: post time, first delivery's time, first delivery's [fingerprint]. */
    private val seen = object : LinkedHashMap<String, LongArray>(64, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LongArray>?) = size > MAX
    }
    @Volatile private var reported = false
    @Volatile private var reportedDiffers = false

    enum class Delivery { FIRST, DUPLICATE, DUPLICATE_TEXT_DIFFERS }

    /**
     * Review N2: a content-free fingerprint of a post's title and text, a hash kept in memory with the key only (never logged or
     * stored). Two deliveries of one post with different fingerprints read different text (D4: one binding may read it redacted).
     */
    fun fingerprint(title: CharSequence?, text: CharSequence?): Long =
        ((title?.toString() ?: "\u0001") + "\u0000" + (text?.toString() ?: "\u0001")).hashCode().toLong()

    /**
     * [Delivery.FIRST] for the first delivery of ([key], [postTime]); a duplicate for the same post delivered again within
     * [WINDOW_MS] (dropped: the first wins), told apart when its [fingerprint] differs from the first delivery's.
     */
    @Synchronized fun check(key: String, postTime: Long, now: Long, fingerprint: Long): Delivery {
        val prev = seen[key]
        if (prev != null && prev[0] == postTime && now - prev[1] in 0..WINDOW_MS)
            return if (prev[2] == fingerprint) Delivery.DUPLICATE else Delivery.DUPLICATE_TEXT_DIFFERS
        seen[key] = longArrayOf(postTime, now, fingerprint)
        return Delivery.FIRST
    }

    /** True once per connection: the first duplicate since [connected] is reported, later ones are not (log de-duplication). */
    @Synchronized fun reportOnce(): Boolean = (!reported).also { reported = true }

    /** As [reportOnce], for a duplicate whose text differs (its own once-per-connection line). */
    @Synchronized fun reportTextDiffersOnce(): Boolean = (!reportedDiffers).also { reportedDiffers = true }

    /** A (re)connection: duplicates are reported again once. */
    @Synchronized fun connected() { reported = false; reportedDiffers = false }

    /** Tests only. */
    @Synchronized fun clearForTests() { seen.clear(); reported = false; reportedDiffers = false }
}
