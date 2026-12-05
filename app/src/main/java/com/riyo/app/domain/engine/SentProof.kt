package com.riyo.app.domain.engine

import java.util.Locale

/**
 * "Proof, not promises" (Master Contract v2.3 #54): the Privacy Center shows what Android itself counted as sent by Riyo's own
 * app id, so a user can check the no-internet promise instead of trusting it. Pure: the caller passes the value it read from
 * `android.net.TrafficStats.getUidTxBytes(Process.myUid())`.
 *
 * Android counts from when the phone last started (the counters reset at boot), so the wording says exactly that and never
 * "since install". A phone that can't report ([TrafficStats.UNSUPPORTED], or any negative value) gets a plain sentence and no
 * number: an unknown is never shown as 0.
 *
 * DRAFT wording, not yet approved by name: it awaits the owner's approval by name.
 */
object SentProof {
    /** `android.net.TrafficStats.UNSUPPORTED`. */
    const val UNSUPPORTED = -1L

    data class Lines(val headline: String, val detail: String, val counted: Boolean)

    const val SETTINGS_BUTTON = "See it in Android settings"

    fun lines(sentBytes: Long): Lines = when {
        sentBytes < 0 -> Lines(
            headline = "Your phone can't report this",
            detail = "Android on this phone doesn't share how much Riyo has sent. Riyo still has no internet permission, so Android blocks every connection it could make.",
            counted = false,
        )
        sentBytes == 0L -> Lines(
            headline = "0 bytes sent",
            detail = "Since your phone last started, Android has counted nothing sent by Riyo. Android keeps this count, not Riyo.",
            counted = true,
        )
        else -> Lines(
            headline = "${bytes(sentBytes)} sent",
            detail = "Since your phone last started, Android has counted ${bytes(sentBytes)} sent by Riyo. Riyo has no internet permission, so this should be 0.",
            counted = true,
        )
    }

    /** "1 byte", "2,048 bytes": exact, never rounded to KB, so the number can be checked. */
    fun bytes(n: Long): String = if (n == 1L) "1 byte" else String.format(Locale.US, "%,d bytes", n)
}
