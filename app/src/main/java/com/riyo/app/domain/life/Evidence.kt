package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence

/*
 * Phase E — EVIDENCE and LANGUAGE. Health-adjacent wording never lives in UI code: it comes from this
 * registry (population-level guidance and associations, with their source and allowed wording) and
 * passes the HealthLanguagePolicy. Life Tree is a reflection tool, not a medical device: it observes,
 * notes associations cautiously, and never diagnoses, predicts lifespan or claims causes.
 */

enum class EvidenceDomain { SLEEP, PHYSICAL_ACTIVITY, SEDENTARY_BEHAVIOUR, SCREEN_USE, DIGITAL_BEHAVIOUR, RECOVERY }

enum class EvidenceStrength { ESTABLISHED_GUIDANCE, ASSOCIATION, POSSIBLE_RELATIONSHIP, USER_OBSERVATION, UNKNOWN }

data class Evidence(
    val id: String,
    val domain: EvidenceDomain,
    val claim: String,
    val population: String,
    val strength: EvidenceStrength,
    val source: String,
    val allowedLanguage: List<String>,
    val disallowedLanguage: List<String>,
    val minConfidence: Confidence,
    val minDays: Int,
)

/** Versioned, static. Sources to be re-verified before each release (see docs/LIFE_TREE_PLAN.md §8). */
object EvidenceRegistry {
    const val VERSION = 1

    val all: List<Evidence> = listOf(
        Evidence("SLEEP_ADULT_DURATION", EvidenceDomain.SLEEP, "Adults generally need 7 or more hours of sleep a night.", "Adults 18–60",
            EvidenceStrength.ESTABLISHED_GUIDANCE, "CDC sleep guidance; AASM/SRS consensus statement (2015)",
            listOf("Guidance for adults is 7 or more hours of sleep."), listOf("you are not sleeping enough", "sleep deprived"), Confidence.MEDIUM, 7),
        Evidence("SLEEP_REGULARITY", EvidenceDomain.SLEEP, "More regular sleep timing is associated with better rest.", "Adults",
            EvidenceStrength.ASSOCIATION, "Peer-reviewed reviews of sleep regularity",
            listOf("A steadier rhythm is associated with feeling more rested."), listOf("irregular sleep is harming you"), Confidence.MEDIUM, 7),
        Evidence("EVENING_SCREEN_SLEEP", EvidenceDomain.SCREEN_USE, "Evening screen use is associated with later and shorter sleep, most consistently in young people.",
            "Mostly adolescents and young adults", EvidenceStrength.ASSOCIATION, "Systematic reviews and meta-analyses of screen use and sleep",
            listOf("Later evening phone use often appears alongside later rest.", "may be related"), listOf("your phone damaged your sleep", "caused"), Confidence.MEDIUM, 7),
        Evidence("ACTIVITY_ADULT", EvidenceDomain.PHYSICAL_ACTIVITY, "Adults: 150–300 minutes of moderate activity a week.", "Adults 18–64",
            EvidenceStrength.ESTABLISHED_GUIDANCE, "WHO guidelines on physical activity and sedentary behaviour (2020)",
            listOf("Guidance for adults is 150–300 minutes of moderate activity a week."), listOf("you are inactive", "unfit"), Confidence.MEDIUM, 7),
        Evidence("SEDENTARY_LIMIT", EvidenceDomain.SEDENTARY_BEHAVIOUR, "Limiting and breaking up long sitting time is recommended.", "Adults",
            EvidenceStrength.ESTABLISHED_GUIDANCE, "WHO guidelines (2020)", listOf("Breaking up long still stretches is recommended."),
            listOf("sitting is killing you"), Confidence.MEDIUM, 7),
        Evidence("FRAGMENTED_ATTENTION", EvidenceDomain.DIGITAL_BEHAVIOUR, "Frequent interruptions are associated with lower task focus.", "Adults in work settings",
            EvidenceStrength.POSSIBLE_RELATIONSHIP, "Research on interruptions and attention", listOf("Frequent switching may make longer focus harder."),
            listOf("your attention is broken", "brain damage"), Confidence.MEDIUM, 7),
    )

    fun byId(id: String): Evidence? = all.firstOrNull { it.id == id }
}

/** How strong a sentence's claim is. Causation is not a type: Life Tree never states one. */
enum class ClaimType { OBSERVATION, ASSOCIATION, POSSIBLE_IMPACT, GUIDANCE }

data class LifeSentence(val text: String, val type: ClaimType, val confidence: Confidence, val evidenceId: String? = null)

object HealthLanguagePolicy {
    /** Words and phrases Life Tree never says (tested over everything it generates). */
    private val DENY = listOf(
        "addict", "unhealthy", "healthy", "damag", "harm", "years lost", "lost .* years", "lifespan", "life expectancy", "you have ",
        "depress", "anxiet", "disorder", "insomnia", "diagnos", "wasted", "bad habit", "poor behaviour", "poor behavior", "toxic",
        "caused", "causes", "because of your phone", "your phone stole", "health score", "you should be ashamed", "failure",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    fun violations(text: String): List<String> = DENY.filter { it.containsMatchIn(text) }.map { it.pattern }

    fun allowed(text: String): Boolean = violations(text).isEmpty()

    /** A sentence is shown only if its wording passes and its confidence is enough for its claim type. */
    fun gate(s: LifeSentence): LifeSentence? {
        if (!allowed(s.text)) return null
        val need = when (s.type) {
            ClaimType.OBSERVATION -> Confidence.LOW
            ClaimType.ASSOCIATION, ClaimType.POSSIBLE_IMPACT -> Confidence.MEDIUM
            ClaimType.GUIDANCE -> s.evidenceId?.let { EvidenceRegistry.byId(it)?.minConfidence } ?: return null
        }
        return if (s.confidence.ordinal >= need.ordinal) s else null
    }

    /** For a question that sounds medical: the only answer Life Tree gives. */
    const val MEDICAL = "Life Tree reflects patterns in your phone use; it can't assess health. For anything about your health, please talk to a doctor or another qualified professional."
}
