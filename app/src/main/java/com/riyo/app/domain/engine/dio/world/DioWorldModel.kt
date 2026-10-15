package com.riyo.app.domain.engine.dio.world

/*
 * TYPES STUB — replaced by dio-freeze-model at merge.
 * Includes the ADDENDUM fields (DioAreaSummary.needsMeCount/settledRecentCount/activityLevel/lastChanged with delegating
 * needsMe/settled/activity; DioSituation.interpretation).
 *
 * Created by the dio-freeze-ui stream (Stream 2) ONLY so the visual components compile against the shared contract in
 * FREEZE_BRIEF.md. It contains the contract types verbatim and nothing else: no `DioWorldModel.of` implementation (Stream 1
 * owns this file on branch dio-freeze-model and its version wins at merge).
 */

enum class DioGrammar { NEEDS_ME, HAPPENING, SETTLED, UNKNOWN }
enum class DioChangeType { NEEDS_YOU, PROGRESSED, CHANGED, SETTLED }
enum class DioSituationType { DELIVERY, FOOD_ORDER, RIDE, FLIGHT, TRAVEL_BOOKING, BILL, PAYMENT, REFUND, CONVERSATION, MEETING, APPLICATION, OTHER }
enum class DioCoverage { COVERED, PARTIAL, NOT_OBSERVED }

data class DioStage(val label: String, val reached: Boolean, val current: Boolean, val at: Long?)

data class DioSituation(
    val id: String,
    val title: String,
    val type: DioSituationType,
    val areaId: String,
    val state: String,
    val grammar: DioGrammar,
    val statusLine: String,
    val changeType: DioChangeType?,
    val sources: List<String>,
    val evidenceCount: Int,
    val startedAt: Long, val updatedAt: Long,
    val expectedNext: String?,
    val expiresAt: Long?,
    val confidence: Float,
    val coverage: DioCoverage,
    val stages: List<DioStage>,
    val actions: List<String>,
    val interpretation: String?,
)

data class DioAreaSummary(
    val areaId: String,
    val label: String,
    val needsMeCount: Int,          // badge == needsMeCount only
    val happening: Int,
    val settledRecentCount: Int,
    val activityLevel: Float,       // 0..1 from real kept counts
    val coverage: DioCoverage,
    val lastChanged: Long?,
) {
    val needsMe: Int get() = needsMeCount
    val settled: Int get() = settledRecentCount
    val activity: Float get() = activityLevel
}

data class DioChange(val situationId: String, val type: DioChangeType, val title: String, val line: String, val at: Long, val areaId: String)

data class DioWorld(
    val areas: List<DioAreaSummary>,
    val situations: List<DioSituation>,
    val changesSince: List<DioChange>,
    val lastLooked: Long?,
    val coverageGaps: List<LongRange>,
)
