package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.SrioText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Phase K — WHAT EACH PART MEANS. Tapping the tree opens one of these: what you see, what it's based
 * on, how sure Riyo is, and (only with enough evidence) the related guidance. Every sentence passes
 * the HealthLanguagePolicy; correlations are worded as associations.
 */

enum class TreePart { ROOTS, TRUNK, BRANCH, LEAF, SKY, SEASON }

data class PartExplanation(val title: String, val lines: List<String>, val basis: String, val confidence: Confidence, val guidance: String? = null)

object LifeExplain {
    private fun ok(s: String) = s.takeIf { HealthLanguagePolicy.allowed(it) }
    private fun time(at: Long, zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone).toLocalTime().format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

    fun roots(r: LifeReading, days: List<LifeDay>, zone: ZoneId): PartExplanation {
        val s = r.state
        val lines = ArrayList<String>()
        if (s.root == null) lines += "Riyo hasn't measured enough nights yet. Roots grow from your rest window and late-night phone time."
        else lines += when {
            s.root >= 0.6f -> "Your roots look steady: your nights have been fairly consistent."
            s.root >= 0.4f -> "Your roots are settling: your nights have varied a little lately."
            else -> "Your roots look unsettled: your nights have varied more than your usual for a while."
        }
        val recent = days.filter { it.restStart != null }.sortedBy { it.day }.takeLast(7)
        if (recent.size >= 3) {
            val avg = recent.mapNotNull { it.restMs }.average()
            lines += "Estimated rest window, last ${recent.size} nights: about ${SrioText.duration(avg.toLong())}, " +
                "starting around ${time(recent.last().restStart!!, zone)} last night."
        }
        r.patterns.firstOrNull { it.type == LifePatternType.LATE_RHYTHM }?.let { lines += "Your phone was active later than usual on ${it.persistence} of the last ${it.of} nights." }
        r.associations.firstOrNull { (it.a == LifePatternType.LATE_RHYTHM || it.b == LifePatternType.LATE_RHYTHM) && (it.a == LifePatternType.REST_SHORTER || it.b == LifePatternType.REST_SHORTER) }
            ?.let { lines += "Later phone nights coincided with shorter rest windows on ${it.sharedDays} nights. They may be related." }
        val guidance = if (s.confidence.ordinal >= Confidence.MEDIUM.ordinal) EvidenceRegistry.byId("SLEEP_ADULT_DURATION")?.allowedLanguage?.first() else null
        return PartExplanation("Roots: your recovery foundations", lines.mapNotNull(::ok),
            "Estimated rest window (the longest overnight stretch without phone use; not a sleep measurement), its timing, and late-night phone time, against your own usual. Roots change slowly by design.",
            s.confidence, guidance)
    }

    fun trunk(r: LifeReading): PartExplanation {
        val t = r.state.trunk
        val lines = listOfNotNull(
            if (t == null) "Not enough days yet. The trunk grows from how steady your days are." else when {
                t >= 0.65f -> "Your trunk stands straight: your days have kept a steady shape."
                t >= 0.45f -> "Your trunk leans a little: your days have been less regular lately."
                else -> "Your trunk leans: your days have been more fragmented than your usual for a while."
            },
            r.patterns.firstOrNull { it.type == LifePatternType.RHYTHM_STABLE }?.let { "Your rhythm has been steadier this week." },
            r.patterns.firstOrNull { it.type == LifePatternType.FRAGMENTED }?.let { "You had more fragmented periods than usual on ${it.persistence} of the last ${it.of} days." },
            "Tap Year to see your growth rings: one for each week Riyo has measured.",
        )
        return PartExplanation("Trunk: the shape of your days", lines.mapNotNull(::ok),
            "When your phone use starts each day, checks and app switching, against your own usual. Changes slowly.", r.state.confidence,
            if (r.state.confidence.ordinal >= Confidence.MEDIUM.ordinal) EvidenceRegistry.byId("FRAGMENTED_ATTENTION")?.allowedLanguage?.first() else null)
    }

    fun branch(d: Domain, r: LifeReading): PartExplanation {
        val st = r.state.branches[d] ?: BranchState.UNKNOWN
        val line = when (st) {
            BranchState.UNKNOWN -> if (d == Domain.BODY) "Not measured. Allow the step counter in Life Tree settings to grow this branch." else "Not enough measured days for this part of your life yet."
            BranchState.GROWING -> "This branch has been growing: more time here than your usual over the last two weeks."
            BranchState.MORE_ACTIVE -> "A little more active than your usual lately."
            BranchState.STABLE -> "Close to your usual."
            BranchState.QUIET -> "Quieter than your usual lately. That isn't good or bad; it's just different."
            BranchState.RECOVERING -> "Coming back towards your usual."
        }
        val guidance = if (d == Domain.BODY && st != BranchState.UNKNOWN && r.state.confidence.ordinal >= Confidence.MEDIUM.ordinal)
            EvidenceRegistry.byId("ACTIVITY_ADULT")?.allowedLanguage?.first() else null
        return PartExplanation("${d.label} branch", listOfNotNull(ok(line)), d.basis, r.state.confidence, guidance)
    }

    fun leaf(day: LocalDate, s: LifeState?, d: LifeDay?): PartExplanation {
        val title = day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
        if (d == null || s?.leaf == null) return PartExplanation(title, listOf("This day wasn't fully measured, so its leaf is faint."), "Android usage records for the day.", Confidence.LOW)
        val lines = listOfNotNull(
            s.leaf.label + ".",
            d.screenMs?.let { "On screen: ${SrioText.duration(it)}." },
            d.longestFocusMs?.takeIf { it >= 10 * 60_000L }?.let { "Longest uninterrupted stretch: ${SrioText.duration(it)}." },
            d.awayMs?.let { "Away from the phone (waking hours): ${SrioText.duration(it)}." },
            d.steps?.let { "Steps: $it." },
            "The leaf's veins follow the day's rhythm: when your phone was in use.",
        )
        return PartExplanation(title, lines.mapNotNull(::ok), "That day's Android usage records and, if allowed, steps. Leaves are never good or bad; they're the shape of a day.", Confidence.MEDIUM)
    }

    fun sky(r: LifeReading, sun: SunVisual, zone: ZoneId): PartExplanation {
        val s = r.state
        val lines = listOfNotNull(
            when (s.atmosphere) {
                Atmosphere.CLEAR -> "A clear sky: nothing about your recent digital rhythm stands out."
                Atmosphere.STILL -> "A still sky: you've had longer uninterrupted stretches lately."
                Atmosphere.WIND -> "A light wind: more app switching than your usual lately."
                Atmosphere.MIST -> "A little mist: more fragmented periods than your usual lately."
                Atmosphere.RESTLESS_NIGHT -> "A restless night sky: your phone was active later than usual on several recent nights."
                Atmosphere.SOFT_CLOUD -> "Soft clouds: your rhythm has been shifting from night to night."
            },
            sun.sunrise?.let { rise -> sun.sunset?.let { set -> "Sunrise ${time(rise, zone)}, sunset ${time(set, zone)}" + if (sun.approximate) " (approximate, from your time zone)." else "." } },
            "Digital weather describes your phone rhythm, not your health.",
        )
        return PartExplanation("Sky: your digital weather", lines.mapNotNull(::ok), "App switching, checks, focus stretches and late-night use, against your own usual, only when a change persists.", s.confidence)
    }

    fun season(s: LifeState): PartExplanation {
        val se = s.season
        val lines = if (se == null) listOf("No season yet. Seasons appear when a change in your patterns holds for a week or more.")
        else listOfNotNull(se.meaning, s.seasonSince?.let { "Since ${it.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))}." },
            s.seasonCandidate?.let { "A change towards ${it.label.lowercase()} has started; it needs to hold for a week before the season turns." })
        return PartExplanation("Season", lines, "Seasons are metaphors for longer trends in your patterns. They are never a description of your health or mood.", s.confidence)
    }
}
