package com.riyo.app.domain

import com.riyo.app.domain.engine.CaptureClass
import com.riyo.app.domain.engine.CaptureClassifier
import com.riyo.app.domain.engine.CaptureDisposition
import com.riyo.app.domain.engine.CaptureIgnoreReason
import com.riyo.app.domain.engine.CaptureInput
import com.riyo.app.domain.engine.CaptureVerdict
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.util.TimeZone

/**
 * S1 (OWNER-CAPTURE-RULINGS-2, OWNER-CAPTURE-S1S4-ANSWERS): every post gets one of KEEP / KEEP-LIVE / COUNT ONLY /
 * IGNORE, deterministically, from flag patterns of the audited shade (Phase 2, 191 items) and, for ongoing items, the
 * existing event extractor on the system Space. Synthetic texts only.
 */
class CaptureClassifierTest {
    private val own = "com.riyo.app"
    private val c = CaptureClassifier()

    private fun item(
        pkg: String = "com.example.app", ongoing: Boolean = false, flags: Int = 0, category: String? = null,
        title: String = "Hello", text: String = "A plain update",
    ) = CaptureInput(pkg, ongoing, flags or (if (ongoing) CaptureInput.FLAG_ONGOING_EVENT else 0), category, title, text, postedAt = 1_760_000_000_000L)

    private fun verdict(i: CaptureInput, paused: Boolean = false) = c.classify(i, ownPackage = own, paused = paused)
    private fun assertClass(expected: CaptureClass, v: CaptureVerdict) {
        assertEquals(CaptureDisposition.COUNT_ONLY, v.disposition)
        assertEquals(expected, v.captureClass)
        assertNull(v.ignoreReason)
    }

    // ---- Live cards from the audited shade: ONGOING_EVENT, no foreground service, no category.

    @Test fun ongoingRecognisedDeliveryIsKeepLive() {
        val v = verdict(item("com.flipkart.android", ongoing = true, title = "Your order is out for delivery",
            text = "Package with order ID OD1234567890 arrives today"))
        assertEquals(CaptureDisposition.KEEP_LIVE, v.disposition)
        assertEquals(CaptureClass.KEEP_LIVE, v.captureClass)
    }

    @Test fun ongoingTripStartedRideIsKeepLive() {
        val v = verdict(item("com.ubercab", ongoing = true, title = "Trip started", text = "Your driver is heading to the drop point"))
        assertEquals(CaptureDisposition.KEEP_LIVE, v.disposition)
        assertEquals(CaptureClass.KEEP_LIVE, v.captureClass)
    }

    @Test fun ongoingRescheduledTravelIsKeepLive() {
        val v = verdict(item("com.cleartrip.android", ongoing = true, title = "Flight rescheduled",
            text = "Your flight XY-123 is rescheduled to 18:40"))
        assertEquals(CaptureDisposition.KEEP_LIVE, v.disposition)
    }

    @Test fun sameFlagsWithBookingOrPromoTextIsOngoingUnclassified() {
        listOf(
            item("com.cleartrip.android", ongoing = true, title = "Booking confirmed", text = "Your hotel stay for 14 Oct is confirmed"),
            item("com.oyo.example", ongoing = true, title = "Your stay", text = "Room 204 is ready for you"),
            item("com.myntra.android", ongoing = true, title = "Big sale is live", text = "Flat 50% off, shop now"),
            item("com.fsn.nykaa", ongoing = true, title = "Free delivery today", text = "Get it delivered in 2 hours. Hurry!"),
            item("com.truecaller", ongoing = true, title = "Caller ID", text = "Caller ID is active"),
            item("com.flipkart.android", ongoing = true, title = "Deals of the day", text = "Lowest price on phones"),
        ).forEach { assertClass(CaptureClass.ONGOING_UNCLASSIFIED, verdict(it)) }
    }

    @Test fun anOngoingOneTimeCodeOrMeetingIsNotALiveCard() {
        // The extractor recognises these, but they are not an order, trip, ride or delivery.
        assertClass(CaptureClass.ONGOING_UNCLASSIFIED, verdict(item(ongoing = true, title = "Sign in", text = "123456 is your verification code")))
        assertClass(CaptureClass.ONGOING_UNCLASSIFIED, verdict(item(ongoing = true, title = "Team sync", text = "The meeting is rescheduled to 4 pm")))
    }

    // ---- Media, progress, service and system.

    @Test fun mediaIsCountedAsMedia() {
        val twitter = item("com.twitter.android", ongoing = true, flags = CaptureInput.FLAG_FOREGROUND_SERVICE,
            category = CaptureInput.CATEGORY_TRANSPORT, title = "Now playing", text = "Space audio")
        assertClass(CaptureClass.MEDIA, verdict(twitter))
        assertClass(CaptureClass.MEDIA, verdict(item(category = CaptureInput.CATEGORY_TRANSPORT)))
    }

    @Test fun progressServiceAndSystem() {
        assertClass(CaptureClass.PROGRESS, verdict(item(ongoing = true, category = CaptureInput.CATEGORY_PROGRESS, title = "Downloading", text = "40%")))
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item(ongoing = true, flags = CaptureInput.FLAG_FOREGROUND_SERVICE, title = "Running", text = "Syncing")))
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item(category = CaptureInput.CATEGORY_SERVICE)))
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item(category = CaptureInput.CATEGORY_SYSTEM)))
    }

    // ---- S1-A (OWNER-S1-APPROVAL-1012): live-card recognition comes before the service/progress exclusions.

    private val trip = "Trip started" to "Your driver is heading to the drop point"
    private val parcel = "Your order is out for delivery" to "Package with order ID OD1234567890 arrives today"

    private fun assertLive(v: CaptureVerdict) {
        assertEquals(CaptureDisposition.KEEP_LIVE, v.disposition)
        assertEquals(CaptureClass.KEEP_LIVE, v.captureClass)
        assertNull(v.ignoreReason)
    }

    @Test fun aRecognisedForegroundServiceRideIsALiveCard() {
        assertLive(verdict(item("com.ubercab", ongoing = true, flags = CaptureInput.FLAG_FOREGROUND_SERVICE, title = trip.first, text = trip.second)))
    }

    @Test fun aRecognisedProgressDeliveryIsALiveCard() {
        assertLive(verdict(item("com.flipkart.android", ongoing = true, category = CaptureInput.CATEGORY_PROGRESS, title = parcel.first, text = parcel.second)))
        assertLive(verdict(item("com.flipkart.android", ongoing = true, flags = CaptureInput.FLAG_FOREGROUND_SERVICE,
            category = CaptureInput.CATEGORY_PROGRESS, title = parcel.first, text = parcel.second)))
    }

    @Test fun aRecognisedStatusCardMarkedServiceOrProgressIsLiveEvenWhenNotOngoing() {
        // The ruling keys on the marking ("even when Android marks them foreground-service or progress"), not on ONGOING.
        assertLive(verdict(item("com.ubercab", flags = CaptureInput.FLAG_FOREGROUND_SERVICE, title = trip.first, text = trip.second)))
        assertLive(verdict(item("com.flipkart.android", category = CaptureInput.CATEGORY_PROGRESS, title = parcel.first, text = parcel.second)))
    }

    @Test fun theServiceAndSystemCategoriesAloneDoNotMakeALiveCard() {
        // Not ongoing, not a foreground service, not progress: the ruling names only those markings.
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item("com.ubercab", category = CaptureInput.CATEGORY_SERVICE, title = trip.first, text = trip.second)))
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item("com.ubercab", category = CaptureInput.CATEGORY_SYSTEM, title = trip.first, text = trip.second)))
        // Ongoing is a live-card candidate whatever its category (recognition comes before service/system).
        assertLive(verdict(item("com.ubercab", ongoing = true, category = CaptureInput.CATEGORY_SERVICE, title = trip.first, text = trip.second)))
    }

    @Test fun unrecognisedServiceAndProgressKeepTheirClass() {
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item(ongoing = true, flags = CaptureInput.FLAG_FOREGROUND_SERVICE, title = "Running", text = "Syncing")))
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item(flags = CaptureInput.FLAG_FOREGROUND_SERVICE, title = "Backup", text = "Uploading photos")))
        assertClass(CaptureClass.PROGRESS, verdict(item(ongoing = true, category = CaptureInput.CATEGORY_PROGRESS, title = "Downloading", text = "40%")))
        assertClass(CaptureClass.PROGRESS, verdict(item(category = CaptureInput.CATEGORY_PROGRESS, title = "Big sale is live", text = "Flat 50% off, shop now")))
        // Hidden content is never recognised, so never live.
        assertClass(CaptureClass.SERVICE_SYSTEM, verdict(item("com.ubercab", ongoing = true, flags = CaptureInput.FLAG_FOREGROUND_SERVICE,
            title = "Uber", text = "Sensitive notification content hidden")))
    }

    @Test fun mediaAndSummariesStayExcludedEvenWithLiveWording() {
        assertClass(CaptureClass.MEDIA, verdict(item("com.ubercab", ongoing = true, flags = CaptureInput.FLAG_FOREGROUND_SERVICE,
            category = CaptureInput.CATEGORY_TRANSPORT, title = trip.first, text = trip.second)))
        assertClass(CaptureClass.GROUP_SUMMARY, verdict(item("com.ubercab", ongoing = true, flags = CaptureInput.FLAG_GROUP_SUMMARY,
            title = trip.first, text = trip.second)))
    }

    @Test fun aRecognisedPlainNotificationIsStillKeep() {
        // Not ongoing, no service or progress marking: captured exactly as today.
        assertEquals(CaptureVerdict.KEEP, verdict(item("com.ubercab", title = trip.first, text = trip.second)))
    }

    // ---- S1-B: "Don't collect" (by package, before any content is read).

    @Test fun dontCollectIsIgnoredAsExcludedAfterOwnAndPause() {
        val i = item(ongoing = true, title = trip.first, text = trip.second)
        val v = c.classify(i, own, paused = false, excluded = true)
        assertEquals(CaptureDisposition.IGNORE, v.disposition)
        assertEquals(CaptureIgnoreReason.EXCLUDED, v.ignoreReason)
        assertNull("no class: never in the per-class table", v.captureClass)
        assertEquals("pause first: counts nothing", CaptureIgnoreReason.PAUSED, c.classify(i, own, paused = true, excluded = true).ignoreReason)
        assertEquals(CaptureIgnoreReason.OWN, c.classify(i.copy(packageName = own), own, paused = false, excluded = true).ignoreReason)
    }

    @Test fun theGateNeedsOnlyThePackage() {
        assertEquals(CaptureIgnoreReason.OWN, CaptureClassifier.gate(own, own, paused = true, excluded = true)?.ignoreReason)
        assertEquals(CaptureIgnoreReason.PAUSED, CaptureClassifier.gate("com.example.app", own, paused = true, excluded = true)?.ignoreReason)
        assertEquals(CaptureIgnoreReason.EXCLUDED, CaptureClassifier.gate("com.example.app", own, paused = false, excluded = true)?.ignoreReason)
        assertNull("not ignored: content is classified next", CaptureClassifier.gate("com.example.app", own, paused = false, excluded = false))
    }

    @Test fun noClearOnlyStaysKeep() {
        val v = verdict(item(flags = CaptureInput.FLAG_NO_CLEAR, title = "Account notice", text = "Your statement is ready"))
        assertEquals(CaptureDisposition.KEEP, v.disposition)
        assertNull(v.captureClass)
    }

    @Test fun ongoingNoClearIsStillCountOnly() {
        assertClass(CaptureClass.ONGOING_UNCLASSIFIED, verdict(item(ongoing = true, flags = CaptureInput.FLAG_NO_CLEAR, title = "VPN", text = "Connected")))
    }

    @Test fun groupSummaries() {
        assertClass(CaptureClass.GROUP_SUMMARY, verdict(item(flags = CaptureInput.FLAG_GROUP_SUMMARY, title = "3 new messages", text = "")))
        // An ongoing summary, or one of a media app: the summary rule comes first.
        assertClass(CaptureClass.GROUP_SUMMARY, verdict(item(ongoing = true, flags = CaptureInput.FLAG_GROUP_SUMMARY)))
        assertClass(CaptureClass.GROUP_SUMMARY, verdict(item(flags = CaptureInput.FLAG_GROUP_SUMMARY or CaptureInput.FLAG_FOREGROUND_SERVICE,
            category = CaptureInput.CATEGORY_TRANSPORT)))
    }

    @Test fun emptyIsCountedAsEmpty() {
        assertClass(CaptureClass.EMPTY, verdict(item(title = "", text = "")))
        assertClass(CaptureClass.EMPTY, verdict(item(title = "  ", text = "\n")))
        // Ongoing wins over empty: an empty ongoing item is "ongoing, unclassified".
        assertClass(CaptureClass.ONGOING_UNCLASSIFIED, verdict(item(ongoing = true, title = "", text = "")))
    }

    @Test fun anOrdinaryNotificationIsKeep() {
        val v = verdict(item("com.whatsapp", category = "msg", title = "A friend", text = "See you at six"))
        assertEquals(CaptureVerdict.KEEP, v)
    }

    // ---- Content hidden by Android or the app.

    @Test fun hiddenContentIsNeverALiveCard() {
        val hidden = item("com.flipkart.android", ongoing = true, title = "Flipkart", text = "Sensitive notification content hidden")
        assertClass(CaptureClass.ONGOING_UNCLASSIFIED, verdict(hidden))
        // Not ongoing: kept as today (the placeholder is not blank).
        assertEquals(CaptureVerdict.KEEP, verdict(hidden.copy(isOngoing = false, flags = 0)))
        assertEquals(CaptureVerdict.KEEP, verdict(item(title = "Contents hidden", text = "")))
    }

    // ---- Own notifications and pause: nothing is counted.

    @Test fun ownNotificationsAreIgnored() {
        listOf(item(own), item(own, ongoing = true), item(own, flags = CaptureInput.FLAG_GROUP_SUMMARY), item(own, title = "", text = "")).forEach {
            val v = verdict(it)
            assertEquals(CaptureDisposition.IGNORE, v.disposition)
            assertEquals(CaptureIgnoreReason.OWN, v.ignoreReason)
            assertNull("own: no class, nothing counted", v.captureClass)
            assertEquals("own wins over pause", CaptureIgnoreReason.OWN, verdict(it, paused = true).ignoreReason)
        }
    }

    @Test fun pauseCountsNothing() {
        listOf(
            item(), item(ongoing = true), item(flags = CaptureInput.FLAG_GROUP_SUMMARY), item(category = CaptureInput.CATEGORY_TRANSPORT),
            item(title = "", text = ""), item("com.ubercab", ongoing = true, title = "Trip started", text = "Your driver is heading to the drop point"),
        ).forEach {
            val v = verdict(it, paused = true)
            assertEquals(CaptureDisposition.IGNORE, v.disposition)
            assertEquals(CaptureIgnoreReason.PAUSED, v.ignoreReason)
            assertNull(v.captureClass)
        }
    }

    @Test fun effectivePauseIsProcessingOffOrCaptureLocked() {
        assertEquals(false, CaptureClassifier.isPaused(processingEnabled = true, captureLocked = false))
        assertEquals(true, CaptureClassifier.isPaused(processingEnabled = false, captureLocked = false))
        assertEquals(true, CaptureClassifier.isPaused(processingEnabled = true, captureLocked = true))
        assertEquals(true, CaptureClassifier.isPaused(processingEnabled = false, captureLocked = true))
    }

    // ---- Determinism.

    private val matrix: List<CaptureInput> by lazy {
        val texts = listOf(
            "Your order is out for delivery" to "Package with order ID OD1234567890 arrives today",
            "Trip started" to "Your driver is heading to the drop point",
            "Flight rescheduled" to "Your flight XY-123 is rescheduled to 18:40",
            "Booking confirmed" to "Your hotel stay for 14 Oct is confirmed",
            "Big sale is live" to "Flat 50% off, shop now",
            "Flipkart" to "Sensitive notification content hidden",
            "" to "",
        )
        val pkgs = listOf("com.flipkart.android", "com.ubercab", "com.cleartrip.android", "com.example.app", own)
        val flagSets = listOf(0, CaptureInput.FLAG_ONGOING_EVENT, CaptureInput.FLAG_GROUP_SUMMARY, CaptureInput.FLAG_FOREGROUND_SERVICE, CaptureInput.FLAG_NO_CLEAR)
        val cats = listOf(null, CaptureInput.CATEGORY_TRANSPORT, CaptureInput.CATEGORY_PROGRESS, "msg")
        pkgs.flatMap { p -> flagSets.flatMap { f -> cats.flatMap { cat -> texts.map { (t, x) ->
            CaptureInput(p, f and CaptureInput.FLAG_ONGOING_EVENT != 0, f, cat, t, x, postedAt = 1_760_000_000_000L)
        } } } }
    }

    @Test fun sameInputSameVerdictRegardlessOfTimeZone() {
        val base = matrix.map { verdict(it) }
        assertEquals("repeatable", base, matrix.map { verdict(it) })
        listOf("Asia/Kolkata", "Pacific/Kiritimati", "America/Adak", "UTC").forEach { z ->
            val zoned = CaptureClassifier(NotificationProcessor(extractor = RuleBasedEventExtractor(ZoneId.of(z))))
            assertEquals("extractor zone $z", base, matrix.map { zoned.classify(it, own, paused = false) })
        }
        val saved = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            assertEquals("default zone", base, matrix.map { CaptureClassifier().classify(it, own, paused = false) })
        } finally {
            TimeZone.setDefault(saved)
        }
    }

    @Test fun userRulesAndSpaceOverridesDoNotChangeTheVerdict() {
        // A user rule moving the ride app to Shopping changes the Space the app shows it in...
        val ride = item("com.ubercab", ongoing = true, title = "Trip started", text = "Your driver is heading to the drop point")
        val raw = RawNotification("k", ride.packageName, ride.appName, ride.title, ride.text, postedAt = ride.postedAt)
        val move = Rule(scope = RuleScope.APP, action = RuleAction.MOVE_TO_SPACE, packageName = ride.packageName, targetSpace = Category.SHOPPING)
        val mute = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = ride.packageName)
        val p = NotificationProcessor()
        assertNotEquals("the rule does move it", p.process(raw, ScoringContext()).space.space, p.process(raw, ScoringContext(rules = listOf(move, mute))).space.space)
        // ...but capture classification reads only the system Space: it takes no rules at all.
        assertEquals(CaptureDisposition.KEEP_LIVE, verdict(ride).disposition)
    }

    @Test fun theExcludedSetMeansExactlyWhatIngestPolicyDecides() {
        val rules = listOf(
            Rule(scope = RuleScope.APP, action = RuleAction.EXCLUDE, packageName = "com.a"),
            Rule(scope = RuleScope.SENDER, action = RuleAction.EXCLUDE, packageName = "com.b", sender = "X"),
            Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = "com.c"),
            Rule(scope = RuleScope.APP, action = RuleAction.MOVE_TO_SPACE, packageName = "com.d", targetSpace = Category.WORK),
            Rule(scope = RuleScope.CATEGORY, action = RuleAction.EXCLUDE, category = Category.NEWS),
        )
        val set = com.riyo.app.domain.engine.IngestPolicy.excludedPackages(rules)
        listOf("com.a", "com.b", "com.c", "com.d", "com.e").forEach { p ->
            assertEquals(p, com.riyo.app.domain.engine.IngestPolicy.decide(p, true, rules, own) == com.riyo.app.domain.engine.IngestPolicy.Decision.SKIP_EXCLUDED_APP, p in set)
        }
    }
}
