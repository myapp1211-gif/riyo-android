package com.riyo.app.service

/**
 * OWNER-P0-ANSWERS-2-1012 (1): why a group summary of another app just left the shade, so the items Android removes with
 * it (REASON_GROUP_SUMMARY_CANCELED, delivered in the same moment, just after) can take that reason. In memory only,
 * identity only (group key, package, reason, time): no content. Kept for [WINDOW_MS], at most [MAX] entries.
 * Riyo's own cancel of a summary is remembered as [BY_RIYO] (F2): an item Android takes with it is never your action.
 */
object GroupRemovals {
    const val WINDOW_MS = 2_000L
    const val MAX = 64
    /** Not an Android reason: Riyo itself cancelled this summary (its orphan tidy). */
    const val BY_RIYO = -1

    private class Entry(val pkg: String, val reason: Int, val at: Long)
    private val entries = LinkedHashMap<String, Entry>()

    @Synchronized fun summaryRemoved(groupKey: String, pkg: String, reason: Int, now: Long = System.currentTimeMillis()) {
        prune(now)
        entries.remove(groupKey)
        entries[groupKey] = Entry(pkg, reason, now)
        while (entries.size > MAX) entries.remove(entries.keys.first())
    }

    /**
     * The reason [groupKey]'s summary left with, within the window. An auto-grouped item can carry a different group
     * identity than Android's own summary, so the newest summary removal of the same app in the window is used then.
     */
    @Synchronized fun reasonFor(groupKey: String?, pkg: String, now: Long = System.currentTimeMillis()): Int? {
        prune(now)
        groupKey?.let { entries[it] }?.takeIf { it.pkg == pkg }?.let { return it.reason }
        return entries.values.lastOrNull { it.pkg == pkg }?.reason
    }

    @Synchronized internal fun sizeForTests(now: Long = System.currentTimeMillis()): Int { prune(now); return entries.size }
    @Synchronized internal fun clearForTests() = entries.clear()

    private fun prune(now: Long) { entries.values.removeAll { now - it.at > WINDOW_MS || it.at > now } }
}
