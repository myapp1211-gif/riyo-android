package com.riyo.app.domain.zone

/**
 * The curated pool an alias is made from (draft 5.2): calm, nature words only. An alias is never typed, never derived from a name,
 * contact, location, install id or Moment text; it is a pure function of the injected [ZoneRandom].
 *
 * Z4 signed as recommended (R3): a stable alias the user can reset, chosen from offered ones, never typed. Z0 only supports generating,
 * offering and parsing.
 * OPEN: Z-alias-list (the word list and deny list below are Z0's own starter lists; the owner, and counsel for the deny list, must review
 * them before any real alias is issued; a deny list can never be complete).
 */
object AliasWords {
    val adjectives: List<String> = listOf(
        "Quiet", "Soft", "Blue", "Gentle", "Still", "Warm", "Open", "Slow", "Bright", "Calm", "Pale", "Silver",
        "Golden", "Misty", "Early", "Kind", "Clear", "Faint", "Mellow", "Hushed", "Amber", "Green", "Sunlit", "Patient",
    )
    val nouns: List<String> = listOf(
        "Cedar", "River", "Moon", "Ember", "Willow", "Sky", "Meadow", "Harbor", "Lantern", "Pebble", "Maple", "Cloud",
        "Brook", "Fern", "Lake", "Dune", "Orchard", "Tide", "Aspen", "Birch", "Reed", "Valley", "Dawn", "Thistle",
    )

    /** Reserved and look-alike words an alias must never carry (draft 5.2). Compared case-insensitively on letters only. */
    private val denied = listOf("riyo", "lio", "zone", "admin", "administrator", "moderator", "mod", "support", "staff", "official", "system", "team", "help", "owner")

    fun isDenied(word: String): Boolean {
        val w = word.lowercase().filter { it.isLetter() }
        return denied.any { it == w || (it.length >= 4 && w.contains(it)) }
    }
}

/** A pseudonym such as "Quiet Cedar". The constructor is private: the only ways in are [AliasGenerator.generate] and [AliasGenerator.parse]. */
class ZoneAlias private constructor(val text: String) {
    override fun equals(other: Any?) = other is ZoneAlias && other.text == text
    override fun hashCode() = text.hashCode()
    override fun toString() = text

    internal companion object {
        fun of(text: String) = ZoneAlias(text)
    }
}

object AliasGenerator {
    private const val SUFFIX_RANGE = 90

    fun generate(random: ZoneRandom, withSuffix: Boolean = false): ZoneAlias {
        val adjective = AliasWords.adjectives[random.nextInt(AliasWords.adjectives.size)]
        val noun = AliasWords.nouns[random.nextInt(AliasWords.nouns.size)]
        val suffix = if (withSuffix) " " + (10 + random.nextInt(SUFFIX_RANGE)) else ""
        return ZoneAlias.of("$adjective $noun$suffix")
    }

    /** A few distinct choices to pick from. The user chooses; nobody types (draft 5.2). */
    fun offer(random: ZoneRandom, count: Int = 3, withSuffix: Boolean = false): List<ZoneAlias> {
        val maxDistinct = AliasWords.adjectives.size * AliasWords.nouns.size
        require(count in 1..maxDistinct)
        val out = LinkedHashSet<ZoneAlias>()
        while (out.size < count) out += generate(random, withSuffix)
        return out.toList()
    }

    /** Accepts only text that is exactly a pool combination (for example an alias echoed back by a service). Anything else is null. */
    fun parse(text: String): ZoneAlias? {
        val parts = text.split(" ")
        if (parts.size !in 2..3) return null
        if (parts[0] !in AliasWords.adjectives || parts[1] !in AliasWords.nouns) return null
        if (parts.size == 3 && (parts[2].length != 2 || !parts[2].all { it in '0'..'9' })) return null
        return ZoneAlias.of(text)
    }
}
