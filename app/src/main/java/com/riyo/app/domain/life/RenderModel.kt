package com.riyo.app.domain.life

import java.time.LocalDate
import kotlin.random.Random

/*
 * Phase G — LIFE TREE RENDER MODEL. The UI draws only this: geometry and visual states derived from
 * LifeState, the user's days and the real sun. Deterministic: the same inputs and seed give the same
 * tree (the seed is created once per install, so every user's tree is their own). Every visual here
 * has a data basis (docs/LIFE_TREE_PLAN.md §10); nothing is decorative randomness.
 */

enum class TreeStage(val label: String) { SEED("A seed"), SAPLING("A sapling"), YOUNG("A young tree"), MATURE("A grown tree") }

data class RootVisual(val depth: Float, val spread: Float, val steadiness: Float, val known: Boolean)
data class TrunkVisual(val height: Float, val thickness: Float, val leanDeg: Float, val texture: Float, val known: Boolean)
data class BranchVisual(
    val domain: Domain, val angleDeg: Float, val length: Float, val vigor: Float, val state: BranchState,
    val bud: Boolean, val blossom: Boolean,
)
data class LeafVisual(
    val day: LocalDate, val branch: Int, val t: Float, val side: Int, val type: LeafType?,
    /** The day's rhythm: six 4-hour shares of its screen time (vein pattern); empty when unknown. */
    val veins: List<Float>, val age: Float, val fallen: Boolean,
)
data class SunVisual(val elevationDeg: Double, val azimuthDeg: Double, val sunrise: Long?, val sunset: Long?, val approximate: Boolean, val hour: Float)

data class LifeTreeRenderModel(
    val seed: Long,
    val stage: TreeStage,
    val growth: Float,
    val roots: RootVisual,
    val water: Float?,
    val trunk: TrunkVisual,
    val branches: List<BranchVisual>,
    val leaves: List<LeafVisual>,
    val soil: Float,
    val fireflies: Int,
    val season: Season?,
    val atmosphere: Atmosphere,
    val atmosphereIntensity: Float,
    val sun: SunVisual,
    val completeness: Completeness,
    val sentence: String,
    val mood: LifeMood,
) {
    /** The whole tree in words (accessibility; never colour alone). */
    val description: String get() = buildList {
        add(stage.label)
        season?.let { add("${it.label} season") }
        add("${atmosphere.label.lowercase()} sky")
        if (roots.known) add(if (roots.steadiness >= 0.6f) "steady roots" else if (roots.steadiness >= 0.4f) "roots settling" else "unsettled roots")
        val growing = branches.filter { it.state == BranchState.GROWING }.map { it.domain.label }
        if (growing.isNotEmpty()) add("growing: ${growing.joinToString()}")
        add("${leaves.count { !it.fallen }} leaves for recent days")
        if (fireflies > 0) add("$fireflies fireflies for time returned")
    }.joinToString(", ") + ". " + sentence
}

object LifeTreeRenderer {
    /** Branch angles from vertical, fixed per domain so the tree keeps its shape as it grows. */
    private val ANGLES = mapOf(
        Domain.REST to -72f, Domain.RELATIONSHIPS to -52f, Domain.LEARNING to -30f, Domain.WORK to -10f,
        Domain.CREATION to 12f, Domain.BODY to 32f, Domain.PERSONAL to 54f, Domain.DIGITAL to 74f,
    )

    private fun vigor(s: BranchState) = when (s) {
        BranchState.GROWING -> 1f; BranchState.MORE_ACTIVE -> 0.85f; BranchState.STABLE -> 0.7f
        BranchState.RECOVERING -> 0.65f; BranchState.QUIET -> 0.45f; BranchState.UNKNOWN -> 0.35f
    }

    fun stage(growth: Float) = when { growth < 0.12f -> TreeStage.SEED; growth < 0.4f -> TreeStage.SAPLING; growth < 0.8f -> TreeStage.YOUNG; else -> TreeStage.MATURE }

    /** The day's rhythm as six 4-hour shares (the leaf's veins). */
    fun veins(d: LifeDay?): List<Float> {
        val h = d?.hourScreenMin ?: return emptyList()
        val buckets = (0 until 6).map { b -> (b * 4 until b * 4 + 4).sumOf { h[it] }.toFloat() }
        val total = buckets.sum()
        return if (total <= 0f) List(6) { 0f } else buckets.map { it / total }
    }

    /** Which branch a day's leaf grows on: the domain the day spent most time in, or Rest for a restful day. */
    private fun branchFor(d: LifeDay?, type: LeafType?, order: List<Domain>): Int {
        val dom = when {
            type == LeafType.RECOVERY -> Domain.REST
            type == LeafType.ACTIVE -> Domain.BODY
            d != null && d.domainMinutes.isNotEmpty() -> d.domainMinutes.maxBy { it.value }.key
            else -> Domain.PERSONAL
        }
        return order.indexOf(dom).coerceAtLeast(0)
    }

    fun model(
        state: LifeState,
        history: List<LifeState>,
        days: List<LifeDay>,
        sentence: String,
        seed: Long,
        sun: SunVisual,
        buds: Set<Domain> = emptySet(),
        blossoms: Set<Domain> = emptySet(),
        leafDays: Int = 42,
    ): LifeTreeRenderModel {
        val rnd = Random(seed)
        val g = state.growth
        val stage = stage(g)
        val order = ANGLES.keys.toList()
        val jitter = order.associateWith { (rnd.nextFloat() - 0.5f) * 8f }
        val leanSign = if (rnd.nextBoolean()) 1f else -1f
        val root = state.root
        val trunkS = state.trunk
        val branches = if (stage == TreeStage.SEED) emptyList() else order.map { dom ->
            val st = state.branches[dom] ?: BranchState.UNKNOWN
            BranchVisual(dom, ANGLES.getValue(dom) + jitter.getValue(dom), (0.22f + 0.4f * vigor(st)) * (0.4f + 0.6f * g), vigor(st), st,
                bud = dom in buds, blossom = dom in blossoms)
        }
        val byDay = days.associateBy { it.day }
        val recent = history.filter { it.day > state.day.minusDays(leafDays.toLong()) && it.day <= state.day }.sortedBy { it.day }
        val leafRnd = Random(seed xor 0x5EEDL)
        val leaves = recent.mapIndexedNotNull { i, s ->
            if (stage == TreeStage.SEED) return@mapIndexedNotNull null
            val age = 1f - (i + 1f) / recent.size
            val d = byDay[s.day]
            // Fragmented and digitally full days fall after three days and become soil.
            val fallen = (s.leaf == LeafType.FRAGMENTED || s.leaf == LeafType.DIGITALLY_FULL) && s.day <= state.day.minusDays(3)
            LeafVisual(s.day, branchFor(d, s.leaf, order), 0.35f + 0.6f * leafRnd.nextFloat(), if (leafRnd.nextBoolean()) 1 else -1, s.leaf, veins(d), age, fallen)
        }
        return LifeTreeRenderModel(
            seed = seed, stage = stage, growth = g,
            roots = RootVisual(depth = 0.06f + 0.16f * (root ?: 0.5f) * (0.3f + 0.7f * g), spread = 0.18f + 0.3f * (root ?: 0.5f) * (0.3f + 0.7f * g),
                steadiness = root ?: 0.5f, known = root != null),
            water = state.water,
            trunk = TrunkVisual(height = 0.12f + 0.38f * g, thickness = 0.012f + 0.05f * g * (0.6f + 0.4f * (trunkS ?: 0.5f)),
                leanDeg = (1f - (trunkS ?: 1f)) * 9f * leanSign, texture = 1f - (trunkS ?: 0.7f), known = trunkS != null),
            branches = branches,
            leaves = leaves,
            soil = state.soil,
            fireflies = ((state.returnedMin ?: 0) / 10).coerceIn(0, 12),
            season = state.season,
            atmosphere = state.atmosphere,
            atmosphereIntensity = state.atmosphereIntensity,
            sun = sun,
            completeness = state.completeness,
            sentence = sentence,
            mood = state.mood,
        )
    }
}
