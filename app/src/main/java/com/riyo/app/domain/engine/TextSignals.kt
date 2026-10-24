package com.riyo.app.domain.engine

/** A ride's progress, read from the notification text (never from the ride app's private data). */
enum class RideStage { NONE, BOOKED, ASSIGNED, ARRIVING, STARTED, COMPLETED }

/**
 * Lightweight, explainable text features extracted from a notification.
 *
 * These are deliberately simple regexes. They are one *input* to the priority engine,
 * not the whole decision: category, sender, rules, frequency and learned behavior are
 * weighed alongside them. An on-device ML model could later produce the same struct.
 */
data class TextSignals(
    val amount: String? = null,
    val isDebit: Boolean = false,
    val isCredit: Boolean = false,
    val isBillOrDue: Boolean = false,
    val deadlineSoon: Boolean = false,
    val urgent: Boolean = false,
    val securityAlert: Boolean = false,
    val isOtp: Boolean = false,
    val isPromotional: Boolean = false,
    val scheduleChange: Boolean = false,
    val deliveryUpdate: Boolean = false,
    val workAction: Boolean = false,
    val socialLowValue: Boolean = false,
    val bankMentioned: Boolean = false,
    val workContext: Boolean = false,
    /**
     * Bank boilerplate like "Not you? Call 1800…". Common on every debit SMS, so it is
     * NOT treated as a security alert by itself (v0.1 over-scored this).
     */
    val disputePrompt: Boolean = false,
    /**
     * Android (15+) or the app replaced the real text with a placeholder such as
     * "Sensitive notification content hidden". Riyo must not guess what was behind it.
     */
    val contentHidden: Boolean = false,
    /** 2C V2: the message is only a greeting, thanks, "ok", an emoji or a media placeholder. */
    val smallTalk: Boolean = false,
    /** 2C V2: a routine notice (balance, statement ready) that asks nothing of the user. */
    val routineInfo: Boolean = false,
    /** 2C V2: where a ride is (booked → driver assigned → arriving → completed), when it is a ride. */
    val rideStage: RideStage = RideStage.NONE,
    /** 2C V2: names a meeting or an occasion that matters when it moves (exam, interview, doctor…). */
    val occasion: Boolean = false,
    /**
     * DIO V1, E1 (DD-2): the message is a reach-out ask ("call me", "are you there?", "kahan ho"; [ReachOutLexicon] v1).
     * A signal only: the Attention Policy decides whether it may reach the user (KNOWN sender, mode, once per instance).
     */
    val reachOutAsk: Boolean = false,
    /**
     * MIO M-A: a rupee amount the text names as a balance or a limit ("Avl Bal Rs 50,000", "credit limit Rs 1,00,000"). It is
     * never a transaction amount ([amount] stays null for it), but the text still talks about money, see [mentionsMoney].
     */
    val otherAmount: String? = null,
    /** MIO: [amount] is a MINIMUM due ("Min Amt Due"), the only amount the text gives; a total, when present, is always preferred. */
    val amountIsMinimum: Boolean = false,
) {
    /** A transaction (or due) amount was found. A balance- or limit-only text has none: never a guess, never zero. */
    val hasMoney: Boolean get() = amount != null
    /** Any rupee amount at all, including a balance or a limit; keeps the classification of balance notices as before. */
    val mentionsMoney: Boolean get() = amount != null || otherAmount != null
    val amountValue: Double? get() = amount?.replace(",", "")?.toDoubleOrNull()

    companion object {
        private val opts = setOf(RegexOption.IGNORE_CASE)

        /**
         * Registered SMS sender codes of Indian banks, as they appear after the operator prefix
         * ("AX-ICICIB", "VM-HDFCBK", "JD-SBIINB"). "\bicici\b" alone misses them because the code
         * continues with a letter, so a failed-payment SMS from ICICI was not read as financial.
         */
        const val BANK_SENDER_CODES =
            "icicib|icicit|hdfcbk|hdfcbn|sbiinb|sbibnk|sbicrd|atmsbi|axisbk|axisbn|kotakb|kotakm|idfcfb|yesbnk|pnbsms|" +
                "canbnk|boiind|unionb|indbnk|iobchn|ubiofc|cbssbi|federl|fedbnk|rblbnk|aubank|indusb|citibk|hsbcin|scbank|amexin|bobtxn|barodab"

        // Includes Hinglish: "paise kat gaye" (debited), "refund aa gaya" (credited).
        private val DEBIT = Regex("""\b(debited|spent|withdrawn|deducted|paid|sent to|purchase of|txn of|transaction of|kat (gaye|gaya|gya|gye|gayi|gyi)|kaat liya)\b""", opts)
        private val CREDIT = Regex("""\b(credited|received|refund(ed)?|deposited|(paise|paisa|payment|refund|salary|amount) aa (gaye|gaya|gya|gye|gayi|gyi))\b""", opts)
        // DIO V1 lexicon v1 (owner, 2026-10-08): "renewal", "renew by", "expires on" are obligations, not promotions.
        private val DUE = Regex("""\b(due|overdue|pay by|last date|bill (is )?(generated|ready)|emi|minimum amount|outstanding|renewal|renew by|expires on)\b""", opts)
        private val DEADLINE = Regex("""\b(today|tonight|tomorrow|eod|end of day|within \d+ ?(hours?|hrs?|mins?|minutes?)|expir(es|ing|y)|ends? (soon|today|tonight)|by \d{1,2}(:\d{2})? ?(am|pm)?|in \d+ ?(mins?|minutes|hours?))\b""", opts)
        private val URGENT = Regex("""\b(urgent|asap|immediately|action required|important|critical|final (notice|reminder)|declined|failed|fail ho (gaya|gayi|gya|gyi)|blocked|overdrawn|insufficient)\b""", opts)
        private val SECURITY = Regex("""\b(suspicious|unauthori[sz]ed (transaction|access|login|activity)|fraudulent|fraud (alert|detected|warning)|new (device|login|sign[- ]?in)|sign[- ]?in attempt|login attempt|password (changed|reset)|security alert|account (locked|compromised))\b""", opts)
        // Also app codes written as "482-913" / "482 913" ("Your WhatsApp code is 482-913", "Login code: 482913").
        private val OTP = Regex("""\b(otp|one[- ]time (password|pin|code)|verification code|security code|\d{4,8} is your|\d{3}[- ]\d{3} is your|(login|log[- ]in|sign[- ]?in|confirmation|access|registration|authentication|auth|whatsapp|telegram|instagram|facebook|google) code|code( is|:)\s*\d{3}[- ]?\d{3,5})\b""", opts)
        private val PROMO = Regex("""(\b(offer|sale|discount|cashback|coupon|deal|deals|limited[- ]time|hurry|shop now|place your order|order (now|today|tonight)|buy now|get yours|unbox|exclusive|flat \d+|buy \d+|free delivery|lowest price|grab|don't miss|last chance|win|reward points|recommended for you|trending)\b|\d+\s?% ?off)""", opts)
        private val SCHEDULE = Regex("""\b(rescheduled|moved to|postponed|cancel(l)?ed|delayed|gate (change|changed)|platform (change|changed)|time changed|new time|updated to|boarding)\b""", opts)
        private val DELIVERY = Regex("""\b(out for delivery|arriving|arrives|delivered|shipped|dispatched|on the way|on its way|picked up|driver|rider|reached|order (is )?(ready|confirmed|placed)|eta)\b""", opts)
        /** Real order evidence: a delivery word only counts with one of these (or a courier/rider), never alone. */
        private val ORDER_EVIDENCE = Regex("""\b(your order|order (id|no|number|#)|order\s*#?\s*[a-z]*\d[a-z0-9-]{4,}|package|parcel|shipment|consignment|awb|tracking (id|number|no)|your (item|items|purchase|shipment|package|parcel)|items? (has|have|was|were) (been )?(shipped|delivered|dispatched))\b""", opts)
        private val CARRIER = Regex("""\b(driver|rider|captain|delivery (partner|executive|agent|boy)|courier|valet)\b""", opts)
        /** Marketing that merely talks about delivery: "free delivery", "delivered to your door", "get it delivered in 2 hours". */
        private val MARKETING_DELIVERY = Regex("""\b(free|fast|express|same[- ]day|next[- ]day|quick|instant) delivery\b|\bdelivered (to|at) your (door|doorstep|home)\b|\b(get (it |them )?|gets? )delivered\b|\bdelivered in (under )?\d+|\bdelivery in (under )?\d+|\bdelivered (right )?by \d|\bdelivered (tomorrow|tonight)\b|\bdelivery available\b|\bif you order\b""", opts)
        private val WORK_ACTION = Regex("""\b(replied|mentioned you|@you|assigned|review (requested|your)|approve|approval|invited you|meeting|invoice|proposal|deadline|client|shared (a|the) (doc|file)|pull request|pr #|ticket)\b""", opts)
        private val SOCIAL_LOW = Regex("""\b(liked|reacted|started following|new followers?|is live|went live|posted (a|new)|new (post|story|reel|video)|suggested for you|people you may know|you have \d+ new|see what|memories)\b""", opts)
        private val BANK = Regex("""\b(sbi|hdfc|icici|axis|kotak|yes bank|pnb|bank of baroda|canara|idfc|indusind|federal bank|au bank|rbl|citi|hsbc|amex|a/c|acct|account no|upi|neft|imps|rtgs|credit card|debit card|bank|$BANK_SENDER_CODES)\b""", opts)
        private val DISPUTE = Regex("""\b(not you|not done by you|not initiated by you|if not (done|initiated|made) by you|report (it|fraud|unauthori[sz]ed))\b""", opts)
        private val WORK_CONTEXT = Regex("""\b(meeting|invoice|proposal|client|deadline|project|standup|sprint|review|report|contract|interview|office|team|manager|quarterly|q[1-4])\b""", opts)

        private val HIDDEN = Regex("""\b(sensitive notification content hidden|(notification )?contents? hidden|hidden for your privacy)\b""", opts)

        // ---- 2C V2: message meaning
        private val SMALL_TALK = Regex(
            """^(good ?(morning|mrng|night|evening|afternoon|day)|gm|gn|hi+|hello+|hey+|hola|namaste|thanks?|thank you( so much)?|thx|ty|""" +
                """ok+|okay|k+|done|sure|cool|nice|great|awesome|lol+|ha(ha)+|hehe+|congrats|congratulations|happy birthday|hbd|""" +
                """welcome|good one|see you|see ya|bye|good luck|all the best|photo|image|sticker|gif|video|audio|voice message|document)""" +
                """( (all|everyone|team|guys|folks|bro|sir|mam|maam|dear|friends|ji|buddy|to you|you too))*$""",
            opts,
        )
        private val ROUTINE = Regex("""\b(available balance|avl\.? bal|balance is|your balance|statement (is )?(ready|generated|available)|e-?statement|mini statement|account summary)\b""", opts)
        private val OCCASION = Regex("""\b(meeting|call|sync|standup|interview|appointment|exam|exams|test|quiz|viva|class|classes|lecture|doctor|hospital|surgery|results?|admit card|submission|wedding|ceremony)\b""", opts)
        private val RIDE_CONTEXT = Regex("""\b(driver|captain|cab|ride|trip|pick-?up|uber|ola|rapido)\b""", opts)
        private val RIDE_COMPLETED = Regex("""\b((trip|ride) (is )?(completed|complete|ended|finished)|thanks for (riding|travelling|traveling)|arrived at your destination|rate your (trip|ride|driver))\b""", opts)
        private val RIDE_STARTED = Regex("""\b((trip|ride) (has )?(started|begun)|you('re| are) on (your|the) (way|trip)|enjoy your (ride|trip)|on trip)\b""", opts)
        private val RIDE_ARRIVING = Regex("""\b(\d+ ?(min|mins|minutes?) away|arriving (now|shortly|soon|in)|is arriving|has arrived|is here|(arrived|reached|waiting) at (your |the )?pick-?up|at (your|the) pick-?up)\b""", opts)
        private val RIDE_ASSIGNED = Regex("""\b((driver|captain) (has been |is )?(assigned|allotted|allocated|confirmed)|assigned (a|your) (driver|captain)|(driver|captain) (is )?on (the|their|his|her) way)\b""", opts)
        private val RIDE_BOOKED = Regex("""\b(is booked|booking (is )?confirmed|(ride|trip) (is )?(booked|confirmed|requested)|finding (you a|your|a) (driver|ride|captain)|looking for (a |your )?(driver|captain))\b""", opts)

        // ---- Hinglish (Roman-script Hindi as it appears in Indian chats and SMS). A small, explainable
        // lexicon for the words that change attention: when, how urgent, what changed, what to do.
        // "Bhai kal client meeting 3 baje hai" → tomorrow + 3 o'clock + meeting + client.
        // Not "abhi" or "aj": both are common names, and a name in the title must not read as urgency.
        private val HI_TIME = Regex("""\b(aaj|kal|parso|aaj raat|shaam tak|subah tak|\d{1,2}(:\d{2})? ?baje)\b""", opts)
        private val HI_URGENT = Regex("""\b(jaldi|jldi|turant|fauran|zaroori|zaruri|jaruri)\b""", opts)
        private val HI_SCHEDULE = Regex("""\b((shift|postpone|prepone|cancel|reschedule) (ho )?(gaya|gayi|gya|gyi|hua|hui|kar diya|kar di)|time badal (gaya|gayi|gya|gyi)|badal (gaya|gayi|gya|gyi))\b""", opts)
        private val HI_ACTION = Regex("""\b(bhej do|bhejo|bhej dena|call karo|call kar(na|o)?|review kar( lo|na)?|check kar( lo|na)?|dekh lo|reply karo)\b""", opts)

        /** "Good morning team 🙏" → true. Anything with a question, request or event in it → false. */
        private fun isSmallTalk(body: String): Boolean {
            if (body.isBlank()) return false
            val words = body.lowercase().replace(Regex("""[^\p{L}\p{Nd}\s']"""), " ").replace("'", "").trim().replace(Regex("""\s+"""), " ")
            if (words.isEmpty()) return true                      // emoji / symbols only
            return words.split(' ').size <= 6 && SMALL_TALK.matches(words)
        }

        private fun rideStage(all: String): RideStage = when {
            !RIDE_CONTEXT.containsMatchIn(all) -> RideStage.NONE
            RIDE_COMPLETED.containsMatchIn(all) -> RideStage.COMPLETED
            RIDE_STARTED.containsMatchIn(all) -> RideStage.STARTED
            RIDE_ARRIVING.containsMatchIn(all) -> RideStage.ARRIVING
            RIDE_ASSIGNED.containsMatchIn(all) -> RideStage.ASSIGNED
            RIDE_BOOKED.containsMatchIn(all) -> RideStage.BOOKED
            else -> RideStage.NONE
        }

        /**
         * Android (15+) or the app replaced the words with a placeholder ("Sensitive notification content hidden"). On the
         * OnePlus 13R, Android 16 hides title and text from Riyo for anything it judges sensitive (device session 15).
         */
        fun isHidden(title: String, text: String): Boolean = HIDDEN.containsMatchIn(text) || (HIDDEN.containsMatchIn(title) && text.isBlank())

        fun extract(title: String, text: String): TextSignals {
            val all = "$title\n$text"
            // Redacted: only the sender/title is real. Read nothing into the placeholder.
            if (isHidden(title, text)) {
                return TextSignals(bankMentioned = BANK.containsMatchIn(title), contentHidden = true)
            }
            val reading = ContextualAmount.read(all)
            val base = TextSignals(
                amount = reading.transaction,
                otherAmount = reading.other,
                amountIsMinimum = reading.transactionIsMinimum,
                isDebit = DEBIT.containsMatchIn(all),
                isCredit = CREDIT.containsMatchIn(all),
                isBillOrDue = DUE.containsMatchIn(all),
                deadlineSoon = DEADLINE.containsMatchIn(all) || HI_TIME.containsMatchIn(all),
                urgent = URGENT.containsMatchIn(all) || HI_URGENT.containsMatchIn(all),
                securityAlert = SECURITY.containsMatchIn(all),
                isOtp = OTP.containsMatchIn(all),
                isPromotional = PROMO.containsMatchIn(all),
                scheduleChange = SCHEDULE.containsMatchIn(all) || HI_SCHEDULE.containsMatchIn(all),
                // A delivery update needs real order evidence or a courier/rider; promotions and delivery-flavoured ads don't count.
                deliveryUpdate = DELIVERY.containsMatchIn(all) && (ORDER_EVIDENCE.containsMatchIn(all) || CARRIER.containsMatchIn(all)) &&
                    !(MARKETING_DELIVERY.containsMatchIn(all) && !ORDER_EVIDENCE.containsMatchIn(all)) &&
                    !(PROMO.containsMatchIn(all) && !ORDER_EVIDENCE.containsMatchIn(all)),
                workAction = WORK_ACTION.containsMatchIn(all) || HI_ACTION.containsMatchIn(all),
                socialLowValue = SOCIAL_LOW.containsMatchIn(all),
                bankMentioned = BANK.containsMatchIn(all),
                workContext = WORK_CONTEXT.containsMatchIn(all),
                disputePrompt = DISPUTE.containsMatchIn(all),
                occasion = OCCASION.containsMatchIn(all),
                rideStage = rideStage(all),
                // The message body decides; for chats the title is just a name.
                reachOutAsk = ReachOutLexicon.isReachOut(text),
            )
            val actionable = base.urgent || base.securityAlert || base.isOtp || base.scheduleChange || base.mentionsMoney ||
                base.isBillOrDue || base.workAction
            return base.copy(
                // The message body decides; for chats the title is just a name.
                smallTalk = !actionable && isSmallTalk(text.ifBlank { title }),
                routineInfo = ROUTINE.containsMatchIn(all) && !base.isDebit && !base.urgent && !base.securityAlert && !base.isBillOrDue,
            )
        }
    }
}
