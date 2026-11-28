package com.riyo.app.look2

/**
 * Values recorded AT THE LOOK 2 BASE, before any Look 2 edit (Look 2 plan R5 section 8 step 1: "Record the base values"), by
 * Look2BaseRecorder run on the base commit, and pasted here by the builder with the base commit named. They are never recorded
 * from the Look 2 build itself. Until the builder fills them, every value is [UNRECORDED] and the tests that read one fail with
 * that word, so a missing recording can never pass.
 *
 * Keys: scene.<light|dark>.<HOME|DIO>.<hour>.aboveBar.hash (P-41 (2)); <light|dark>.tio.bounds, <light|dark>.tio.mask.count and
 * <light|dark>.tio.mask.hash (P-41 (5)); home.attentionBranch (P-41 (6)); frozen.shortfalls (L2-T4, Master's Q-N1 (a)).
 */
internal object Look2Recorded {
    const val UNRECORDED = "UNRECORDED-AT-BASE"
    /** The base commit the values below were recorded at (the builder fills it). */
    const val BASE_COMMIT = UNRECORDED

    private val values: Map<String, String> = mapOf(
        // Filled by the builder from Look2BaseRecorder's output at the base; nothing is recorded from the Look 2 build.
    )

    fun of(key: String): String = values[key] ?: "$UNRECORDED($key)"
}
