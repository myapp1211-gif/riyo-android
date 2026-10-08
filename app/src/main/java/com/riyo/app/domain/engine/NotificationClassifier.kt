package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RawNotification

data class Classification(
    val category: Category,
    /** 0..1. Package-map hits are high confidence; keyword fallbacks are lower. */
    val confidence: Float,
    val reason: String,
)

/**
 * Seam for replacing the rules with an on-device model or (opt-in) LLM later.
 * Implementations must be pure and fast: this runs for every notification.
 */
interface NotificationClassifier {
    fun classify(notification: RawNotification, signals: TextSignals): Classification
}

/** Mirrors android.content.pm.ApplicationInfo.CATEGORY_* without importing Android. */
object AppCategoryHint {
    const val GAME = 0
    const val AUDIO = 1
    const val VIDEO = 2
    const val IMAGE = 3
    const val SOCIAL = 4
    const val NEWS = 5
    const val MAPS = 6
    const val PRODUCTIVITY = 7
}

/** Mirrors android.app.Notification.CATEGORY_* string values. */
object AndroidNotificationCategory {
    const val MESSAGE = "msg"
    const val EMAIL = "email"
    const val CALL = "call"
    const val EVENT = "event"
    const val REMINDER = "reminder"
    const val ALARM = "alarm"
    const val SOCIAL = "social"
    const val PROMO = "promo"
    const val NAVIGATION = "navigation"
    const val TRANSPORT = "transport" // media playback controls
}

class RuleBasedClassifier(
    /**
     * DIO V1: packages read by content in addition to [CONTEXTUAL_PACKAGES]. Production passes none; tests pass
     * [TEST_PACKAGES] so `adb shell cmd notification post` fixtures keep classifying by content.
     */
    private val extraContextual: Set<String> = emptySet(),
) : NotificationClassifier {

    override fun classify(notification: RawNotification, signals: TextSignals): Classification {
        val pkg = notification.packageName

        // 1. Apps whose meaning depends on content (SMS, email, dialers). In India most bank
        //    alerts arrive by SMS, so the SMS app must be read by content, not by package.
        if (pkg in CONTEXTUAL_PACKAGES || pkg in extraContextual) return classifyByContent(notification, signals, fromContextualApp = true)

        // 2. Curated package map: highest confidence.
        PACKAGE_MAP[pkg]?.let { return Classification(it, 0.95f, "Known app: ${notification.appName}") }
        PREFIX_MAP.entries.firstOrNull { pkg.startsWith(it.key) }?.let {
            return Classification(it.value, 0.85f, "Known app family: ${notification.appName}")
        }

        // 3. A bank named in the title (e.g. "HDFC Bank") is a strong finance signal.
        if (BANK_TITLE.containsMatchIn(notification.title)) {
            return Classification(Category.FINANCE, 0.8f, "Sender looks like a bank")
        }

        // 4. The category the posting app declared on its notification.
        when (notification.androidCategory) {
            AndroidNotificationCategory.MESSAGE, AndroidNotificationCategory.CALL ->
                return Classification(Category.PERSONAL, 0.75f, "App marked it as a message")
            AndroidNotificationCategory.EVENT, AndroidNotificationCategory.REMINDER, AndroidNotificationCategory.ALARM ->
                return Classification(Category.CALENDAR, 0.75f, "App marked it as an event/reminder")
            AndroidNotificationCategory.SOCIAL ->
                return Classification(Category.SOCIAL, 0.7f, "App marked it as social")
            AndroidNotificationCategory.NAVIGATION ->
                return Classification(Category.TRAVEL_DELIVERY, 0.7f, "App marked it as navigation")
            AndroidNotificationCategory.EMAIL ->
                return classifyByContent(notification, signals, fromContextualApp = true)
        }

        // 5. The category the app declared in its manifest (Play Store category-ish).
        when (notification.appCategoryHint) {
            AppCategoryHint.SOCIAL -> return Classification(Category.SOCIAL, 0.65f, "Social app")
            AppCategoryHint.NEWS -> return Classification(Category.NEWS, 0.65f, "News app")
            AppCategoryHint.GAME, AppCategoryHint.AUDIO, AppCategoryHint.VIDEO ->
                return Classification(Category.ENTERTAINMENT, 0.65f, "Media or game app")
            AppCategoryHint.MAPS -> return Classification(Category.TRAVEL_DELIVERY, 0.6f, "Maps app")
            AppCategoryHint.PRODUCTIVITY -> return Classification(Category.WORK, 0.55f, "Productivity app")
        }

        // 6. Last resort: read the text.
        return classifyByContent(notification, signals, fromContextualApp = false)
    }

    private fun classifyByContent(
        n: RawNotification,
        s: TextSignals,
        fromContextualApp: Boolean,
    ): Classification {
        val isEmailApp = n.packageName in EMAIL_PACKAGES || n.androidCategory == AndroidNotificationCategory.EMAIL
        return when {
            s.bankMentioned && (s.hasMoney || s.isOtp || s.isBillOrDue || s.securityAlert) ->
                Classification(Category.FINANCE, 0.8f, "Mentions a bank or payment")
            s.hasMoney && (s.isDebit || s.isCredit || s.isBillOrDue) ->
                Classification(Category.FINANCE, 0.7f, "Looks like a transaction")
            s.scheduleChange && TRAVEL_WORDS.containsMatchIn("${n.title} ${n.text}") ->
                Classification(Category.TRAVEL_DELIVERY, 0.65f, "Travel update")
            s.deliveryUpdate -> Classification(Category.TRAVEL_DELIVERY, 0.6f, "Delivery or ride update")
            s.isPromotional -> Classification(Category.SHOPPING, 0.55f, "Promotional message")
            isEmailApp && (s.workContext || s.workAction) ->
                Classification(Category.WORK, 0.65f, "Email with work context")
            s.workAction && s.workContext -> Classification(Category.WORK, 0.5f, "Work-related text")
            isEmailApp -> Classification(Category.PERSONAL, 0.45f, "Email without work context")
            fromContextualApp -> Classification(Category.PERSONAL, 0.5f, "Message")
            else -> Classification(Category.OTHER, 0.3f, "No strong signal")
        }
    }

    companion object {
        private val BANK_TITLE = Regex(
            """\b(sbi|hdfc|icici|axis bank|kotak|yes bank|pnb|bank of baroda|canara|idfc|indusind|federal bank|au bank|rbl|hsbc|citi|amex|${TextSignals.BANK_SENDER_CODES})\b|\bbank\b""",
            RegexOption.IGNORE_CASE,
        )
        private val TRAVEL_WORDS = Regex(
            """\b(flight|train|bus|pnr|boarding|gate|platform|cab|ride|trip|check-?in)\b""",
            RegexOption.IGNORE_CASE,
        )

        private val EMAIL_PACKAGES = setOf(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail",
            "ch.protonmail.android", "com.samsung.android.email.provider",
        )

        /** Apps where the package says little; content decides the category. */
        val CONTEXTUAL_PACKAGES: Set<String> = EMAIL_PACKAGES + setOf(
            "com.google.android.apps.messaging",   // Google Messages (SMS)
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.truecaller",
        )

        /** Test-only contextual packages (`adb shell cmd notification post`). Never part of production classification (DIO V1). */
        val TEST_PACKAGES: Set<String> = setOf("com.android.shell")

        /**
         * Best-effort map of popular apps (India-first). Package names can change; unknown
         * apps fall through to the Android category hints and content rules below.
         */
        val PACKAGE_MAP: Map<String, Category> = buildMap {
            listOf(
                "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.snapwork.hdfc", "com.hdfcbank.payzapp",
                "com.csam.icici.bank.imobile", "com.axis.mobile", "com.msf.kbank.mobile", "com.google.android.apps.nbu.paisa.user",
                "net.one97.paytm", "com.phonepe.app", "in.org.npci.upiapp", "com.dreamplug.androidapp",
                "com.zerodha.kite3", "com.nextbillion.groww", "com.bankofbaroda.mconnect", "com.idfcfirstbank.optimus",
                // Markets and investing: these declare a generic manifest category and were landing in Work.
                "com.fusionmedia.investing", "com.divum.MoneyControl", "com.tradingview.tradingviewapp",
            ).forEach { put(it, Category.FINANCE) }
            listOf(
                "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
                "com.facebook.orca", "com.google.android.dialer", "com.samsung.android.dialer",
            ).forEach { put(it, Category.PERSONAL) }
            listOf(
                "com.Slack", "com.slack", "com.microsoft.teams", "us.zoom.videomeetings", "com.google.android.apps.meetings",
                "com.atlassian.android.jira.core", "notion.id", "com.asana.app", "com.google.android.apps.docs",
                "com.microsoft.office.officehubrow", "com.github.android", "com.linear", "naukriApp.appModules.login",
            ).forEach { put(it, Category.WORK) }
            listOf(
                "com.instagram.android", "com.facebook.katana", "com.twitter.android", "com.snapchat.android",
                "com.linkedin.android", "com.reddit.frontpage", "com.pinterest", "in.mohalla.sharechat",
                "com.instagram.barcelona", "com.discord",
            ).forEach { put(it, Category.SOCIAL) }
            listOf(
                "in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping", "com.flipkart.android",
                "com.myntra.android", "com.meesho.supply", "com.ril.ajio", "com.fsn.nykaa", "com.bigbasket.mobileapp",
                "com.grofers.customerapp", "com.zeptoconsumerapp", "com.jio.jiomart",
            ).forEach { put(it, Category.SHOPPING) }
            listOf(
                "com.netflix.mediaclient", "com.google.android.youtube", "in.startv.hotstar", "com.spotify.music",
                "com.amazon.avod.thirdpartyclient", "com.graymatrix.did", "com.sonyliv", "com.jio.media.ondemand",
            ).forEach { put(it, Category.ENTERTAINMENT) }
            listOf(
                "com.ubercab", "com.olacabs.customer", "com.rapido.passenger", "in.swiggy.android",
                "com.application.zomato", "com.makemytrip", "com.goibibo", "com.ixigo.train.ixitrain",
                "in.goindigo.android", "cris.org.in.prs.ima", "com.google.android.apps.maps", "com.airbnb.android",
            ).forEach { put(it, Category.TRAVEL_DELIVERY) }
            listOf(
                "com.google.android.calendar", "com.samsung.android.calendar", "com.google.android.deskclock",
                "com.google.android.keep", "com.microsoft.todos", "com.todoist", "com.google.android.apps.tasks",
            ).forEach { put(it, Category.CALENDAR) }
            listOf(
                "com.google.android.apps.magazines", "com.nis.app", "flipboard.app", "bbc.mobile.news.ww",
                "com.toi.reader.activities", "com.ht.news", "com.et.reader.activities",
            ).forEach { put(it, Category.NEWS) }
            listOf("android", "com.android.systemui", "com.google.android.gms", "com.android.vending")
                .forEach { put(it, Category.OTHER) }
        }

        private val PREFIX_MAP: Map<String, Category> = linkedMapOf(
            "com.sbi." to Category.FINANCE,
            "com.hdfc" to Category.FINANCE,
            "com.icici" to Category.FINANCE,
            "com.microsoft.teams" to Category.WORK,
        )
    }
}
