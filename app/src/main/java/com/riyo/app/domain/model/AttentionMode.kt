package com.riyo.app.domain.model

/**
 * The user's current context. A mode changes how Riyo *treats* attention (what surfaces now,
 * what waits, what stays quiet). It never changes classification, Spaces, rules or lifecycle, and
 * it does not control the phone: Android has already shown the original notification.
 */
enum class AttentionMode(val label: String, val description: String, val confirmation: String) {
    NORMAL("Normal", "Your usual attention settings.", "Back to your usual attention settings."),
    WORK("Work", "Prioritize work and important professional communication.", "Riyo will bring work-related attention forward."),
    FOCUS("Focus", "Keep distractions quiet and surface only what matters.", "Riyo will keep low-value notifications quiet until you switch back."),
    SLEEP("Sleep", "Protect your attention while you rest.", "Only protected and genuinely time-sensitive items will surface."),
    WEEKEND("Weekend", "Keep work quieter and let personal things come forward.", "Work will wait unless it's time-sensitive.");

    companion object {
        fun fromName(name: String?): AttentionMode = entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

/** How a mode treats one Space. */
enum class SpaceTreatment(val label: String) {
    LET_THROUGH("Let through"),
    LATER("Later"),
    QUIET("Keep quiet"),
}

/**
 * Per-mode Space treatments: sensible defaults, plus the user's adjustments (Settings → Attention &
 * modes). Normal is never adjusted: it is the baseline.
 */
data class ModeSettings(val overrides: Map<AttentionMode, Map<String, SpaceTreatment>> = emptyMap()) {

    fun treatmentFor(mode: AttentionMode, spaceId: String): SpaceTreatment =
        if (mode == AttentionMode.NORMAL) SpaceTreatment.LET_THROUGH
        else overrides[mode]?.get(spaceId) ?: defaultFor(mode, spaceId)

    fun isAdjusted(mode: AttentionMode, spaceId: String): Boolean = overrides[mode]?.containsKey(spaceId) == true

    /** Set (or with null, reset to the default) one Space's treatment in one mode. */
    fun with(mode: AttentionMode, spaceId: String, treatment: SpaceTreatment?): ModeSettings {
        if (mode == AttentionMode.NORMAL) return this
        val forMode = overrides[mode].orEmpty().toMutableMap()
        if (treatment == null || treatment == defaultFor(mode, spaceId)) forMode.remove(spaceId) else forMode[spaceId] = treatment
        return copy(overrides = (overrides + (mode to forMode)).filterValues { it.isNotEmpty() })
    }

    /** Stored as a string set: "MODE|spaceId|TREATMENT". */
    fun encode(): Set<String> = overrides.flatMap { (mode, spaces) -> spaces.map { (id, t) -> "${mode.name}|$id|${t.name}" } }.toSet()

    companion object {
        fun decode(stored: Set<String>?): ModeSettings {
            val map = mutableMapOf<AttentionMode, MutableMap<String, SpaceTreatment>>()
            stored.orEmpty().forEach { line ->
                val parts = line.split('|')
                if (parts.size != 3) return@forEach
                val mode = AttentionMode.entries.firstOrNull { it.name == parts[0] } ?: return@forEach
                val treatment = SpaceTreatment.entries.firstOrNull { it.name == parts[2] } ?: return@forEach
                if (mode != AttentionMode.NORMAL) map.getOrPut(mode) { mutableMapOf() }[parts[1]] = treatment
            }
            return ModeSettings(map)
        }

        private val THROUGH = SpaceTreatment.LET_THROUGH
        private val LATER = SpaceTreatment.LATER
        private val QUIET = SpaceTreatment.QUIET

        /** Defaults per mode. Custom Spaces use the "Other" column. Safety and time-sensitive items bypass all of this. */
        fun defaultFor(mode: AttentionMode, spaceId: String): SpaceTreatment {
            val space = SpaceIds.defaultOf(spaceId) ?: Category.OTHER
            return when (mode) {
                AttentionMode.NORMAL -> THROUGH
                AttentionMode.WORK -> when (space) {
                    Category.FINANCE, Category.WORK, Category.TRAVEL_DELIVERY, Category.CALENDAR -> THROUGH
                    Category.PERSONAL, Category.OTHER -> LATER
                    Category.SOCIAL, Category.SHOPPING, Category.ENTERTAINMENT, Category.NEWS -> QUIET
                }
                AttentionMode.FOCUS -> when (space) {
                    Category.FINANCE, Category.TRAVEL_DELIVERY, Category.CALENDAR -> THROUGH
                    Category.WORK, Category.PERSONAL, Category.OTHER -> LATER
                    Category.SOCIAL, Category.SHOPPING, Category.ENTERTAINMENT, Category.NEWS -> QUIET
                }
                AttentionMode.SLEEP -> QUIET
                AttentionMode.WEEKEND -> if (space == Category.WORK) LATER else THROUGH
            }
        }
    }
}

/** The mode in effect right now, since when, and its settings. */
data class ModeContext(
    val mode: AttentionMode = AttentionMode.NORMAL,
    val since: Long = 0L,
    val settings: ModeSettings = ModeSettings(),
) {
    companion object { val NORMAL = ModeContext() }
}
