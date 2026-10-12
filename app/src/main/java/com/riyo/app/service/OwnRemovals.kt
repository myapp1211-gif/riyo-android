package com.riyo.app.service

import java.util.concurrent.ConcurrentHashMap

/**
 * Notifications Riyo itself took out of the shade (tidy or relay), so their removal is never recorded as yours or as the
 * app's. Kept for a short while and shared by every listener instance, not consumed by the first callback: Android can
 * deliver one removal more than once (session 24 on the OnePlus: two live bindings of the listener; the second delivery
 * found no mark and recorded "Removed by App" for something Riyo had tidied). A new post with the same key clears the
 * mark, so a later swipe on a re-posted notification is still yours.
 */
object OwnRemovals {
    enum class By { TIDY, RELAY }

    const val TTL_MS = 2 * 60_000L
    private val marks = ConcurrentHashMap<String, Pair<By, Long>>()

    fun mark(key: String, by: By, now: Long = System.currentTimeMillis()) {
        marks.entries.removeIf { now - it.value.second > TTL_MS }
        marks[key] = by to now
    }

    /** The cancel failed. */
    fun unmark(key: String) { marks.remove(key) }

    /** The app posted this key again after Riyo removed it (a second delivery of the same old post changes nothing). */
    fun repostedAt(key: String, postTime: Long) { marks.computeIfPresent(key) { _, v -> if (postTime > v.second) null else v } }

    /**
     * F-R3 (FABLE-P0B2-LANDED-1012): an app re-posted a group summary Riyo marked as its own tidy. A repost racing Riyo's
     * cancel (risk 3) keeps the mark; one posted more than [SUMMARY_GRACE_MS] after the mark is a genuinely new message
     * group, so the mark goes and a later swipe of that group is yours.
     */
    fun summaryRepostedAt(key: String, postTime: Long) {
        marks.computeIfPresent(key) { _, v -> if (postTime - v.second > SUMMARY_GRACE_MS) null else v }
    }

    /** How long after Riyo's tidy mark a summary repost still counts as racing that cancel (F-R3). */
    const val SUMMARY_GRACE_MS = 2_000L

    fun of(key: String, now: Long = System.currentTimeMillis()): By? = marks[key]?.takeIf { now - it.second <= TTL_MS }?.first

    internal fun clearForTests() = marks.clear()
}
