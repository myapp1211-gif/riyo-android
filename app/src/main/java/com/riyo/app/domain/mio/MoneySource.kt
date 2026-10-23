package com.riyo.app.domain.mio

import com.riyo.app.domain.engine.RuleBasedClassifier
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.Category

/**
 * MIO M-A (owner Q10 lock, 2026-10-23): what kind of sender posted a notification that talks about money.
 *
 * Only the first four count as money evidence. An ordinary conversational message ("I received Rs 500 from Ravi.") is a
 * person talking, not a bank or a biller reporting a movement, and it must never become a canonical financial event.
 *
 * The class is decided from the source: the app (package), the Android category the app declared, the conversation flag
 * and the sender/title. It is NEVER decided from the message text alone, so wording cannot turn a chat into evidence.
 * Pure rules: nothing is stored and nothing is logged.
 */
enum class MoneySourceClass(val countsAsMoneyEvidence: Boolean) {
    /** A payment, wallet, UPI or investing app reporting its own transaction (PhonePe, Google Pay, Paytm, CRED, a broker). */
    FINANCIAL_SYSTEM(true),
    /** A bank or card issuer: its own app, or an SMS/mail-app notification whose sender is a bank. */
    BANK_CARD(true),
    /** A biller, merchant or service app reporting a payment or a bill, or an SMS/mail sender that is a business header. */
    BILL_PAYMENT(true),
    /** A chat app, a group conversation, or an SMS/mail notification from a sender nothing identifies as a bank or biller. */
    CONVERSATIONAL(false),
}

/** What the notification itself says about where it came from (no message text). */
data class SourceEvidence(
    val packageName: String,
    val title: String,
    val sender: String? = null,
    val isGroupConversation: Boolean = false,
    /** `Notification.category` as the app set it ("msg", "email", ...). */
    val androidCategory: String? = null,
)

object MoneySources {
    /** Messenger apps: conversational by default, whatever the words say. */
    private val CHAT_PACKAGES = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thoughtcrime.securesms",
        "com.facebook.orca", "com.facebook.mlite", "com.instagram.android", "com.snapchat.android", "com.discord", "jp.naver.line.android",
        "com.viber.voip", "com.skype.raider", "im.vector.app", "com.google.android.apps.dynamite", "com.google.android.talk",
        "com.Slack", "com.slack", "com.microsoft.teams",
    )

    private val BANK_PACKAGE = Regex("""^com\.(sbi|hdfc|icici|axis|msf\.kbank|bankofbaroda|idfcfirstbank|snapwork\.hdfc|csam\.icici)""", RegexOption.IGNORE_CASE)

    /** The system's money apps; the classifier already files these under Finance. */
    private val PAYMENT_PACKAGES = setOf(
        "net.one97.paytm", "com.phonepe.app", "in.org.npci.upiapp", "com.dreamplug.androidapp", "com.google.android.apps.nbu.paisa.user",
        "com.zerodha.kite3", "com.nextbillion.groww", "com.hdfcbank.payzapp", "com.mobikwik_new", "com.freecharge.android",
    )

    /** SMS and mail apps: the package says nothing, the sender decides. */
    private val SMS_OR_MAIL = RuleBasedClassifier.CONTEXTUAL_PACKAGES + RuleBasedClassifier.TEST_PACKAGES

    /** An Indian business sender header: "AX-HDFCBK", "VM-HDFCBK-S", "JD-ELECTR". People are not saved under this shape. */
    private val BUSINESS_HEADER = Regex("""^[A-Za-z]{2}-[A-Za-z0-9]{3,9}(?:-[A-Za-z])?$""")

    /** Billers and money services named in the sender/title (never in the message text). */
    private val BILLER_SENDER = Regex(
        """\b(electricity|power|bescom|msedcl|tneb|bses|tata power|adani|water|gas|indane|bharat ?gas|broadband|airtel|jio|vodafone|vi|bsnl|""" +
            """act fibernet|lic|insurance|dth|tata ?sky|postpaid|municipal|billdesk|bbps|paytm|phonepe|amazon pay|cred|mobikwik|freecharge|""" +
            """netflix|spotify|hotstar|swiggy|zomato|uber|ola|irctc|bookmyshow)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun bankNamed(s: String): Boolean = s.isNotBlank() && TextSignals.extract(s, "").bankMentioned

    fun classify(e: SourceEvidence): MoneySourceClass {
        val pkg = e.packageName
        // 1. A chat app, or any group conversation, is a conversation.
        if (pkg in CHAT_PACKAGES || e.isGroupConversation) return MoneySourceClass.CONVERSATIONAL
        if (RuleBasedClassifier.PACKAGE_MAP[pkg] == Category.PERSONAL && pkg !in SMS_OR_MAIL) return MoneySourceClass.CONVERSATIONAL

        // 2. The system's own money apps and the banks' own apps.
        if (pkg in PAYMENT_PACKAGES) return MoneySourceClass.FINANCIAL_SYSTEM
        if (BANK_PACKAGE.containsMatchIn(pkg)) return MoneySourceClass.BANK_CARD

        val header = e.title.trim()
        val who = e.sender?.trim().orEmpty()

        // 3. SMS and mail apps: only a sender that identifies a bank or a biller counts.
        if (pkg in SMS_OR_MAIL) {
            return when {
                bankNamed(header) || bankNamed(who) -> MoneySourceClass.BANK_CARD
                BILLER_SENDER.containsMatchIn(header) || BILLER_SENDER.containsMatchIn(who) -> MoneySourceClass.BILL_PAYMENT
                BUSINESS_HEADER.matches(header) || BUSINESS_HEADER.matches(who) -> MoneySourceClass.BILL_PAYMENT
                else -> MoneySourceClass.CONVERSATIONAL
            }
        }

        // 4. An unknown app that posts like a messenger (a person as the sender, category "msg") is a conversation.
        if (e.androidCategory == "msg" && who.isNotEmpty() && !bankNamed(header) && !bankNamed(who)) return MoneySourceClass.CONVERSATIONAL

        // 5. Any other app (a merchant, a biller, a service) reporting its own payment.
        return if (bankNamed(header)) MoneySourceClass.BANK_CARD else MoneySourceClass.BILL_PAYMENT
    }
}
