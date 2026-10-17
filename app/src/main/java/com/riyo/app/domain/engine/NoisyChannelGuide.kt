package com.riyo.app.domain.engine

/** One (app, channel) pair and how many updates it posted inside the window. A plain count; never weighted, never a score. */
data class ChannelCount(val packageName: String, val channelId: String, val updates: Int)

/** A channel that qualifies for the guide, with the key that retires it once (the existing "noticed / declined" store). */
data class ChannelGuide(val packageName: String, val channelId: String, val updates: Int) {
    val key: String get() = NoisyChannelGuide.key(packageName, channelId)
}

/**
 * A14 §2.11 (signed 2026-10-15): ongoing and non-removable notifications stay where Android keeps them; Riyo does not capture
 * or duplicate them. For a noisy channel, DEFINED BY COUNTS (never a score), Riyo may show once per channel, in the app, a
 * dismissible one-tap guide to that app's Android notification page. Pure and deterministic.
 *
 * What is counted: posts (updates) of ongoing / non-clearable / foreground-service notifications that the listener already
 * skips, per (package, channel id), kept IN MEMORY ONLY by [ChannelUpdateTally] (no content, nothing persisted).
 */
object NoisyChannelGuide {
    /**
     * OWNER-ADJUSTABLE DEFAULT (A14 §2.11 leaves "noisy" to counts): this many updates from one ongoing channel inside
     * [WINDOW_MS]. Conservative on purpose. A plain count; it is shown as a count, never as a score.
     */
    const val THRESHOLD_UPDATES = 12

    /** The look-back for the count: the last 24 hours. */
    const val WINDOW_MS = 24L * 60 * 60 * 1000

    const val KEY_PREFIX = "chguide:"

    /** The per-channel "shown once" key, stored through the existing sealed noticed / declined keys. */
    fun key(packageName: String, channelId: String): String = "$KEY_PREFIX$packageName:$channelId"

    /** The kinds of post this guide is about: the ones the listener keeps off Home (Android keeps them in the shade). */
    fun isOngoingKind(isOngoing: Boolean, flags: Int): Boolean =
        isOngoing || flags and CaptureInput.FLAG_NO_CLEAR != 0 || flags and CaptureInput.FLAG_FOREGROUND_SERVICE != 0

    /**
     * Media playback and download progress are in progress by nature, not noisy by choice: they are not counted. Neither is a
     * group summary (Android's auto-group summary of an ongoing child is ONGOING|GROUP_SUMMARY|AUTOGROUP_SUMMARY and every
     * re-post would otherwise count as an "update").
     */
    fun isCountable(captureClass: CaptureClass?): Boolean =
        captureClass != CaptureClass.MEDIA && captureClass != CaptureClass.PROGRESS && captureClass != CaptureClass.GROUP_SUMMARY

    /**
     * A14 §2.2(e) protected sources (cell broadcast / emergency alerts, Android System, Find My Device, Google Play services):
     * a source boundary, so the guide never invites switching their channels off. Same set the relay uses.
     */
    fun isGuidable(packageName: String): Boolean =
        packageName !in RelayPolicy.KEEP_PACKAGES && !packageName.startsWith("com.google.android.gms.")

    /**
     * The channels to guide: at or above [threshold], not already shown or dismissed ([declined] holds [key]s), most
     * updates first (ties by package then channel, so the order is stable). Two channels of one app are separate.
     */
    fun qualifying(counts: List<ChannelCount>, declined: Set<String>, threshold: Int = THRESHOLD_UPDATES): List<ChannelGuide> =
        counts.filter { it.updates >= threshold && it.channelId.isNotBlank() && isGuidable(it.packageName) && key(it.packageName, it.channelId) !in declined }
            .distinctBy { it.packageName to it.channelId }
            .map { ChannelGuide(it.packageName, it.channelId, it.updates) }
            .sortedWith(compareByDescending<ChannelGuide> { it.updates }.thenBy { it.packageName }.thenBy { it.channelId })
}

/** Where the guide reads its counts (the live one is in memory; tests use a fake). */
interface ChannelCountSource {
    fun counts(now: Long): List<ChannelCount>
    /** Changes whenever a channel newly reaches the threshold, so a screen can look again. */
    val changes: kotlinx.coroutines.flow.StateFlow<Int>
}

/**
 * Process-lifetime tally of ongoing-post updates per (package, channel id): timestamps only, no content, never persisted.
 * The process restarts often, so after a restart the tally starts empty and can only UNDER-count; it never invents posts
 * Riyo did not see, so a guide is never shown on a count that is bigger than what Riyo watched. Bounded in size.
 */
class ChannelUpdateTally(private val maxChannels: Int = 200, private val perChannelCap: Int = 64) {
    private val lock = Any()
    private val times = LinkedHashMap<Pair<String, String>, ArrayDeque<Long>>()   // access order: least recently updated first

    /** Records one update at [at]. True when this update made the channel reach [NoisyChannelGuide.THRESHOLD_UPDATES]. */
    fun record(packageName: String, channelId: String, at: Long): Boolean = synchronized(lock) {
        val id = packageName to channelId
        val q = times.remove(id) ?: ArrayDeque()
        times[id] = q
        q.addLast(at)
        while (q.size > perChannelCap) q.removeFirst()
        q.removeAll { it < at - NoisyChannelGuide.WINDOW_MS }
        while (times.size > maxChannels) times.remove(times.keys.first())
        q.size == NoisyChannelGuide.THRESHOLD_UPDATES
    }

    fun counts(now: Long): List<ChannelCount> = synchronized(lock) {
        times.mapNotNull { (id, q) ->
            val n = q.count { it > now - NoisyChannelGuide.WINDOW_MS && it <= now }
            if (n > 0) ChannelCount(id.first, id.second, n) else null
        }
    }

    fun clear() = synchronized(lock) { times.clear() }
}
