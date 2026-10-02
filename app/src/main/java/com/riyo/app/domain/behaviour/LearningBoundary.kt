package com.riyo.app.domain.behaviour

import com.riyo.app.domain.model.RiyoNotification

/*
 * THE PRIVACY LEARNING BOUNDARY (docs/RIYO_PRIVACY_LEARNING_BOUNDARY.md). Checked before anything is learned:
 * a notification or an app outside the boundary is still received, ranked and shown as usual (safety first),
 * but Riyo never learns a pattern, a habit or a person from it, and never mentions it in what it has learned.
 *
 * Conservative on purpose: a false "don't learn" costs a missed suggestion; a false "learn" costs trust.
 */
object LearningBoundary {
    /** Sexual or intimate content, dating, and anything explicitly private. */
    private val INTIMATE = Regex("""(?i)\b(sex(ual|ting|y)?|nudes?|naked|porn\w*|xxx|onlyfans|horny|hook ?up|intimate|condoms?|erotic|fetish|nsfw)\b""")
    /** Credentials and secrets. */
    private val SECRET = Regex("""(?i)\b(passwords?|passcodes?|pin (code|number)|cvv|recovery (code|phrase)|seed phrase|private key|2fa backup)\b""")
    /** The app hid the content: Riyo must not guess what was behind it. */
    private val HIDDEN = Regex("""(?i)\b(sensitive notification content hidden|contents? hidden|hidden for your privacy)\b""")
    /** Health conditions people keep private. */
    private val HEALTH = Regex("""(?i)\b(hiv|std|sti|pregnan\w*|abortion|ivf|fertility|psychiatr\w*|therapy session|rehab)\b""")

    /** Apps never learned from: dating, adult, password managers and vaults (by package or name). */
    private val APP = Regex("""(?i)(tinder|bumble|hinge|grindr|okcupid|happn|aisle|truly ?madly|dating|adult|xxx|onlyfans|1password|bitwarden|lastpass|keepass|dashlane|nordpass|password|vault|authenticator)""")

    fun appAllowed(pkg: String, label: String = ""): Boolean = !APP.containsMatchIn(pkg) && !APP.containsMatchIn(label)

    fun allows(n: RiyoNotification): Boolean = n.isDemo || allows(n.packageName, n.appName, n.title, n.text)

    fun allows(pkg: String, appName: String, title: String, text: String): Boolean {
        if (!appAllowed(pkg, appName)) return false
        val s = "$title $text"
        return !INTIMATE.containsMatchIn(s) && !SECRET.containsMatchIn(s) && !HIDDEN.containsMatchIn(s) && !HEALTH.containsMatchIn(s)
    }

    /** What Riyo never learns, in plain words (shown in "What Riyo has learned"). */
    val NEVER = listOf(
        "Sexual or intimate messages, and dating or adult apps",
        "Passwords, PINs, recovery codes, password managers and authenticators",
        "Private health matters",
        "Anything an app hid from the notification",
        "Message text: Riyo learns counts and times, never what was said",
    )
}
