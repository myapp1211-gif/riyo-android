package com.riyo.app.domain.zone

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Test-only seeded random source; counts draws so tests can prove the injected source is the only one used. */
class SeededZoneRandom(seed: Long = 7) : ZoneRandom {
    private val r = java.util.Random(seed)
    var draws = 0
        private set
    override fun nextInt(bound: Int): Int { draws++; return r.nextInt(bound) }
    override fun nextBytes(size: Int): ByteArray { draws++; return ByteArray(size).also { r.nextBytes(it) } }
}

class MutableClock(var now: Instant, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(z: ZoneId): Clock = MutableClock(now, z)
    override fun instant(): Instant = now
}

object Samples {
    /** OPEN: Z5b / threshold not decided. A test-only placeholder; no production value exists anywhere in the zone package. */
    const val TEST_THRESHOLD = 5
    val countPolicy = SmallCountPolicy(TEST_THRESHOLD)
    const val TEXT = "I walked beside the river after work and felt lighter than I have in weeks."

    fun memory(
        ref: String = "m1",
        status: MemoryStatus = MemoryStatus.CONFIRMED,
        occurredAt: Instant = Instant.parse("2026-10-21T08:30:00Z"),
        sensitive: Boolean = false,
        people: Set<String> = setOf("Asha"),
        places: Set<String> = setOf("Lodhi Garden"),
    ) = ZoneMemoryInput(
        ref = MemoryRef(ref), status = status, occurredAt = occurredAt, title = "Evening walk", feeling = "calm",
        valueTags = listOf("rest"), rating = 4, sensitive = sensitive, knownPeopleNames = people, knownPlaceLabels = places,
    )

    fun choices(text: String = TEXT) = ShareChoices(text = text)
}
