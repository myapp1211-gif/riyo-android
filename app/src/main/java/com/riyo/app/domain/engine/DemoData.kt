package com.riyo.app.domain.engine

import com.riyo.app.domain.model.RawNotification
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Realistic sample notifications so the whole pipeline can be exercised on an emulator
 * (where no banking or WhatsApp notifications arrive). They go through exactly the same
 * processing as real ones and are flagged `isDemo` so they can be cleared separately.
 */
object DemoData {
    private const val MIN = 60_000L

    fun generate(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<RawNotification> {
        val fmt = DateTimeFormatter.ofPattern("dd-MMM", Locale.ENGLISH)
        fun inDays(d: Long) = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(d).format(fmt)
        var i = 0
        fun n(
            minutesAgo: Int, pkg: String, app: String, title: String, text: String,
            sender: String? = null, group: Boolean = false, cat: String? = null,
        ) = RawNotification(
            key = "demo|$pkg|${i++}|$now", packageName = pkg, appName = app, title = title, text = text,
            sender = sender, isGroupConversation = group, androidCategory = cat,
            postedAt = now - minutesAgo * MIN, isDemo = true,
        )
        return listOf(
            n(18, "com.google.android.apps.messaging", "Messages", "SBI", "Your A/c XX4521 is debited by Rs.45,000.00 on 30-Sep. Not you? Call 1800-11-2211"),
            n(95, "com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Your credit card payment of ₹12,480 is due tomorrow. Pay now to avoid late fees."),
            n(160, "com.csam.icici.bank.imobile", "iMobile Pay", "ICICI Bank", "Your monthly statement for September is now available."),
            n(40, "com.whatsapp", "WhatsApp", "Amma", "Call me when you're free, it's about Sunday", sender = "Amma", cat = "msg"),
            n(35, "com.whatsapp", "WhatsApp", "College Gang", "Rahul: 😂😂 did you see this", sender = "Rahul", group = true, cat = "msg"),
            n(33, "com.whatsapp", "WhatsApp", "College Gang", "Priya: haha classic", sender = "Priya", group = true, cat = "msg"),
            n(25, "com.google.android.gm", "Gmail", "Ananya (Client)", "Re: Proposal v2 — looks good, a couple of questions before we sign the contract"),
            n(55, "com.Slack", "Slack", "#design-review", "Karan: Meeting moved to 4:30 PM today, same link"),
            n(70, "com.microsoft.teams", "Teams", "Weekly sync", "Deepa mentioned you: can you review the Q3 report by EOD?"),
            n(120, "in.goindigo.android", "IndiGo", "Flight 6E 2134", "Your flight to Bengaluru has been rescheduled. New departure 18:40, gate change to 32."),
            n(45, "in.amazon.mShop.android.shopping", "Amazon", "Arriving today", "Your package with 'Noise-cancelling earbuds' is out for delivery."),
            n(15, "in.amazon.mShop.android.shopping", "Amazon", "Great Indian Festival", "Up to 70% off on electronics. Limited time deals — shop now!"),
            n(200, "com.flipkart.android", "Flipkart", "Big Billion Days", "Flat ₹500 cashback on your next order. Hurry!"),
            n(12, "com.instagram.android", "Instagram", "Instagram", "neha.designs and 14 others liked your photo."),
            n(22, "com.instagram.android", "Instagram", "Instagram", "arjun_k started following you."),
            n(80, "com.instagram.android", "Instagram", "Instagram", "rhea is live now. Watch before it ends."),
            n(130, "com.facebook.katana", "Facebook", "Facebook", "You have 9 new notifications. See what you missed."),
            n(60, "com.netflix.mediaclient", "Netflix", "New episode", "A new episode of your show is now streaming."),
            n(140, "com.google.android.youtube", "YouTube", "Recommended for you", "Trending: 10 productivity tips you've never heard"),
            n(30, "in.swiggy.android", "Swiggy", "Order update", "Your order is on the way! Rider will reach in 12 mins."),
            n(8, "com.google.android.calendar", "Calendar", "Dentist appointment", "Tomorrow at 10:00 AM · Smile Care Clinic"),
            n(240, "com.nis.app", "Inshorts", "Top story", "Markets close higher as IT stocks rally."),
            n(5, "com.google.android.apps.messaging", "Messages", "VM-HDFCBK", "123456 is your OTP for transaction of Rs 2,300. Valid for 5 mins. Do not share."),
            n(300, "com.phonepe.app", "PhonePe", "Payment received", "₹1,200 received from Vikram S via UPI."),
            n(50, "com.google.android.apps.messaging", "Messages", "AD-PWRBIL", "Your electricity bill of Rs 4,820 is due on ${inDays(3)}. Pay via UPI to avoid a late fee."),
            n(28, "com.phonepe.app", "PhonePe", "Payment request", "Rohit Sharma has requested ₹2,500. Approve only if you know the sender."),
            n(210, "com.google.android.apps.messaging", "Messages", "VM-KOTAKB", "EMI of Rs 18,450 for loan A/c XX8812 is due on ${inDays(5)}. Please maintain sufficient balance."),
            n(3, "com.ubercab", "Uber", "Your driver is arriving", "Ravi is 3 mins away in a white Swift, KA 01 AB 1234."),
            n(100, "com.google.android.gm", "Gmail", "Newsletter", "This week in design: 12 links worth your time"),
        )
    }
}
