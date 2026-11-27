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
    /**
     * A business-style or unknown sender whose wording does not show a financial report: kept as an observation, never a money
     * event. "Ambiguous / insufficient" in the owner's three-way policy (financial, conversational, ambiguous).
     */
    AMBIGUOUS(false),
}

/** What the notification itself says about where it came from (no message text). */
data class SourceEvidence(
    val packageName: String,
    val title: String,
    val sender: String? = null,
    val isGroupConversation: Boolean = false,
    /** `Notification.category` as the app set it ("msg", "email", ...). */
    val androidCategory: String? = null,
    /** The message words. Used ONLY together with a business-style sender or an SMS/mail app, never alone (see [FinancialSemantics]). */
    val text: String = "",
)

/**
 * Strong financial semantics (owner, 2026-10-23): payment, debit, credit, transaction, card payment, bill, due, credited, debited,
 * transfer, balance, payment successful. A rupee amount is NOT semantics, and promotional wording is excluded. By itself this never
 * makes a message money evidence: it only decides between "financial" and "ambiguous" for a sender that already looks like a business.
 */
object FinancialSemantics {
    private val STRONG = Regex(
        """\b(payment|debit(?:ed)?|credit(?:ed)?|transaction|txn|card payment|bill|due|transfer(?:red)?|balance|a/c|acct|upi|emi|statement|withdrawn|deducted)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val DUE = Regex("""\b(emi|due|overdue|bill|instal?lment|pay by|payable|outstanding)\b""", RegexOption.IGNORE_CASE)

    /** The wording of an obligation (a bill, a card bill, an EMI falling due). Never a debit or a credit. */
    fun isDueWording(title: String, text: String): Boolean {
        val all = "$title\n$text"
        if (!DUE.containsMatchIn(all)) return false
        val s = TextSignals.extract(title, text)
        return !s.isPromotional && !s.isDebit && !s.isCredit
    }

    fun isStrong(title: String, text: String): Boolean {
        val all = "$title\n$text"
        if (!STRONG.containsMatchIn(all)) return false
        val s = TextSignals.extract(title, text)
        return !s.isPromotional || s.isDebit || s.isCredit
    }
}

object MoneySources {
    /** Messenger apps: conversational by default, whatever the words say. */
    private val CHAT_PACKAGES = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thoughtcrime.securesms",
        "com.facebook.orca", "com.facebook.mlite", "com.instagram.android", "com.snapchat.android", "com.discord", "jp.naver.line.android",
        "com.viber.voip", "com.skype.raider", "im.vector.app", "com.google.android.apps.dynamite", "com.google.android.talk",
        "com.Slack", "com.slack", "com.microsoft.teams",
    )

    /** Package ids that name what the app is: "...bank...", "...pay...", "...finance...". App identity, never message words. */
    /**
     * App identity from the package id, by WHOLE SEGMENTS (split on "." and "_"), never by a substring anywhere: a segment counts when it
     * IS a short money word ("pay", "upi", "credit", "capital", "loan", "loans", "invest", "broking") or when it STARTS WITH or ENDS WITH a
     * longer one ("bank", "wallet", "finance", "finserv", "insurance", "lending"). So "com.synthetic.bank" and "com.example.walletpay" count,
     * but a game package such as "com.example.payday" or "com.studio.creditsroll" does not.
     */
    private val WHOLE_WORDS = setOf("pay", "payments", "payment", "upi", "credit", "capital", "loan", "loans", "invest", "investing", "broking")
    private val LONG_WORDS = listOf("bank", "wallet", "finance", "finserv", "insurance", "lending")
    private fun segments(pkg: String) = pkg.lowercase().split('.', '_').filter { it.isNotEmpty() }
    private fun packageNamesBank(pkg: String) = segments(pkg).any { it.startsWith("bank") || it.endsWith("bank") || it == "banking" }
    private fun packageNamesMoney(pkg: String) = segments(pkg).any { s -> s in WHOLE_WORDS || LONG_WORDS.any { s.startsWith(it) || s.endsWith(it) } }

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

    /** Business-shaped: a DLT header ("AX-ABCDEF"), a company-style name, or an address. People are not saved like this. */
    private val BUSINESS_NAME = Regex(
        """\b(ltd|limited|pvt|private|inc|corp|llp|bank|payments?|pay|billing|services?|finance|finserv|fin|capital|insurance|assurance|life|general|credit|cards?|""" +
            """housing|mutual fund|securities|broking|wealth|loans?|lending|technologies|technology|solutions|alerts?|no-?reply|support|care|emi)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Words that make a sender PERSON-SHAPED: relationship words and common given names and surnames. A short shipped list, not a
     * name database: an unlisted person is not recognised as one. That fails towards keeping an observation for a due notice only
     * (see [classify]); debits and credits are never kept on this basis.
     */
    private val PERSON_WORDS = setOf(
        "mom", "mum", "mummy", "dad", "papa", "amma", "appa", "bhai", "didi", "bro", "sis", "wife", "hubby", "uncle", "aunty", "boss",
        "ravi", "ramesh", "suresh", "rahul", "rohit", "amit", "ajay", "vijay", "sanjay", "anil", "sunil", "manoj", "deepak", "vikram", "arun",
        "kiran", "priya", "pooja", "neha", "anita", "sunita", "kavita", "meena", "asha", "rekha", "sandeep", "mahesh", "ganesh", "naveen",
        "kumar", "singh", "sharma", "gupta", "patel", "shah", "reddy", "iyer", "nair", "verma", "yadav", "mehta", "joshi", "das", "rao",
    )

    private fun personShaped(s: String): Boolean =
        s.isNotBlank() && Regex("""[A-Za-z]+""").findAll(s).any { it.value.lowercase() in PERSON_WORDS }

    private fun businessStyle(s: String): Boolean = s.isNotBlank() && (BUSINESS_HEADER.matches(s) || BUSINESS_NAME.containsMatchIn(s) || '@' in s)

    private fun bankNamed(s: String): Boolean = s.isNotBlank() && TextSignals.extract(s, "").bankMentioned

    /** How well the sender is known. UNRECOGNISED = a business-style or unlisted sender kept on its wording: INFERRED, at most MEDIUM, never shown as a confirmed biller. */
    enum class SourceTrust(val provenance: com.riyo.app.evidence.Provenance, val maxConfidence: com.riyo.app.evidence.Confidence) {
        RECOGNISED(com.riyo.app.evidence.Provenance.OBSERVED, com.riyo.app.evidence.Confidence.HIGH),
        UNRECOGNISED(com.riyo.app.evidence.Provenance.INFERRED, com.riyo.app.evidence.Confidence.MEDIUM),
    }

    fun trustOf(e: SourceEvidence): SourceTrust {
        if (e.packageName !in SMS_OR_MAIL) return SourceTrust.RECOGNISED
        val header = e.title.trim(); val who = e.sender?.trim().orEmpty()
        val known = bankNamed(header) || bankNamed(who) || BILLER_SENDER.containsMatchIn(header) || BILLER_SENDER.containsMatchIn(who)
        return if (known) SourceTrust.RECOGNISED else SourceTrust.UNRECOGNISED
    }

    /**
     * Signed M3 DM-3: exactly step 1 of [classify], read from the app and the conversation flag only (no title, text or sender): a
     * chat app, any group conversation, or a personal app that is not an SMS or mail app. Mio sets such a row aside before any of
     * its words is read. [classify] itself is unchanged (Dio uses it).
     */
    fun isConversationBeforeWords(packageName: String, isGroupConversation: Boolean): Boolean =
        packageName in CHAT_PACKAGES || isGroupConversation ||
            (RuleBasedClassifier.PACKAGE_MAP[packageName] == Category.PERSONAL && packageName !in SMS_OR_MAIL)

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

        // 3. SMS and mail apps: the sender decides, and unknown senders also need strong financial wording (never the amount alone).
        if (pkg in SMS_OR_MAIL) {
            val strong = FinancialSemantics.isStrong(e.title, e.text)
            return when {
                bankNamed(header) || bankNamed(who) -> MoneySourceClass.BANK_CARD
                BILLER_SENDER.containsMatchIn(header) || BILLER_SENDER.containsMatchIn(who) -> MoneySourceClass.BILL_PAYMENT
                businessStyle(header) || businessStyle(who) -> if (strong) MoneySourceClass.BILL_PAYMENT else MoneySourceClass.AMBIGUOUS
                // Not a bank, biller or business-shaped by name. A DUE notice (a bill, a card bill, an EMI) from a sender that is not
                // person-shaped is KEPT: dropping it would hide an obligation (Phase 2C). Debits and credits never take this road.
                strong && FinancialSemantics.isDueWording(e.title, e.text) && !personShaped(header) && !personShaped(who) -> MoneySourceClass.BILL_PAYMENT
                // Otherwise probably a person. Strong wording makes it ambiguous, never financial.
                else -> if (strong) MoneySourceClass.AMBIGUOUS else MoneySourceClass.CONVERSATIONAL
            }
        }

        // 4. An unknown app that posts like a messenger (a person as the sender, category "msg") is a conversation.
        if (e.androidCategory == "msg" && who.isNotEmpty() && !bankNamed(header) && !bankNamed(who)) return MoneySourceClass.CONVERSATIONAL

        // 5. Any other app. Owner Q10 A: an unknown non-chat app is NOT money evidence by default.
        //  - A known money app was handled above. A known shopping, travel/delivery or entertainment app (a merchant that bills the owner)
        //    reporting its own payment counts as a biller/merchant source.
        //  - An app the classifier knows as social, news, work, calendar or "other" never counts.
        //  - An unknown app counts only with strong financial wording AND a business-style or company-style title (or a named biller or
        //    bank); a game, a social app or a shop nobody knows posting "Rs 500 credited" or "Payment received" stays AMBIGUOUS.
        val known = RuleBasedClassifier.PACKAGE_MAP[pkg]
        return when {
            known == Category.FINANCE -> MoneySourceClass.FINANCIAL_SYSTEM
            known == Category.SHOPPING || known == Category.TRAVEL_DELIVERY || known == Category.ENTERTAINMENT -> if (bankNamed(header)) MoneySourceClass.BANK_CARD else MoneySourceClass.BILL_PAYMENT
            known != null -> MoneySourceClass.AMBIGUOUS
            // The app's own identity (its package id names a bank, a payment or a lending app) is source evidence, not message text.
            packageNamesBank(pkg) -> MoneySourceClass.BANK_CARD
            packageNamesMoney(pkg) -> MoneySourceClass.FINANCIAL_SYSTEM
            bankNamed(header) -> MoneySourceClass.BANK_CARD
            FinancialSemantics.isStrong(e.title, e.text) && (BILLER_SENDER.containsMatchIn(header) || businessStyle(header)) -> MoneySourceClass.BILL_PAYMENT
            else -> MoneySourceClass.AMBIGUOUS
        }
    }
}
