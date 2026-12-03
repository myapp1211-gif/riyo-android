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
    const val BASE_COMMIT = "92cdfc88fcdf545ffbbdd5b9e67a932d96ba9b14"

    private val values: Map<String, String> = mapOf(
        // Pasted by the 131 builder from Look2BaseRecorder's and Look2BaseTouchRecorder's output, run on the base 92cdfc88 (WAL-KEEP
        // 130) before any Look 2 edit, 29 Nov 2026 (evidence rt1_look2_131_build_2026-11-29, base_recordings). Nothing here is
        // recorded from the Look 2 build.
        "scene.light.HOME.3.0.aboveBar.hash" to "2301deadfaf9e7c54d217282527343e18ba70d5f5c3a28a35c9c1dbd86c8eb19",
        "scene.light.HOME.6.5.aboveBar.hash" to "cd9f015ed89bc4d6081cbff2d8ccf07debc10996b620a0886854a7a444ea7070",
        "scene.light.HOME.12.0.aboveBar.hash" to "6b68959a33b7df4e335c566702fd4b9bfcda6d841defb55f8720720545adc0d1",
        "scene.light.HOME.18.5.aboveBar.hash" to "fc93fe3c77f20321636120ac1cc497d3ff3bb5e157dea095aa2808f0dc3b4169",
        "scene.light.DIO.3.0.aboveBar.hash" to "faca7edbdfa9016c8dca74467ce6b78d6113917349378cb1477dc76fe3bfaea7",
        "scene.light.DIO.6.5.aboveBar.hash" to "da2eb64750f46d02530b9167aedcd5152aa650be1e656f4657e29ab009f23792",
        "scene.light.DIO.12.0.aboveBar.hash" to "34a4c561b7093347d000da15b2ea3ba92a63af5101f655fed18dbaca36c621f9",
        "scene.light.DIO.18.5.aboveBar.hash" to "1bc378edf359a01f0c92bfe96bff84ed24d92247aedc0a9949c8e5401fcb0430",
        "scene.dark.HOME.3.0.aboveBar.hash" to "2ee2dfd6855d4610c8a35dd31904a5f0e78e9aa79e1a2a5cf4c9e9b64cd8a615",
        "scene.dark.HOME.6.5.aboveBar.hash" to "bcc92f8be8b64115082dc87547abbe1a9f041b24eea0fe3f5b0dbac66fd94762",
        "scene.dark.HOME.12.0.aboveBar.hash" to "365623d2902c572f9996c8f0515bada14f6d25544f8cba09229b73456f6db412",
        "scene.dark.HOME.18.5.aboveBar.hash" to "4b013911906063a3232f1b3fcdb9972f65d5e03bb9e46ecc62c54f51eaca3cd5",
        "scene.dark.DIO.3.0.aboveBar.hash" to "36007dd8cb24ad151ca2751f309d6e6963d986debcdff4d087e2ff1d4477c381",
        "scene.dark.DIO.6.5.aboveBar.hash" to "6cb50ca555cf6cd7c87dc0178374f90362ccfd3292af4bb88f7a92f7bf4cdcab",
        "scene.dark.DIO.12.0.aboveBar.hash" to "6ff8d8af0be5873f2f8ee3913e7daa2d06ad8dcbf5f7390e2460326e3e6c61f2",
        "scene.dark.DIO.18.5.aboveBar.hash" to "5973f7857204e5a1a75c2d421fd69025e06b3ea9f5f32507cd63dc79a131f617",
        "dark.tio.mask.count" to "5156", "dark.tio.mask.hash" to "30954e3a05f06e30332641464e0a5c3c93b479391ca139f87f84326d798540ac",
        "light.tio.mask.count" to "5156", "light.tio.mask.hash" to "30954e3a05f06e30332641464e0a5c3c93b479391ca139f87f84326d798540ac",
        "frozen.shortfalls" to "history: touch height, wants 48.0 dp|history: touch width, wants 48.0 dp|space/WORK: touch width, wants 48.0 dp|trio/settings: touch height, wants 48.0 dp",
        // MP-L2-4 (Master's named pin, 3 Dec 2026): the frozen shortfalls re-recorded on the base 92cdfc88 (run 29) the way the test now
        // reads them: settled, every control brought into view, the full drawn size. None. The four above were each a control cut by
        // an edge, read at its cut size (history: Expired 86x32 seen 23x32, Instagram 353x65 seen 353x31; space/WORK: Handled 81x36 seen
        // 11x36; trio/settings: Clear Tio history 116x40 seen 116x17). The old value is kept above; the test reads this key.
        "frozen.shortfalls.mpl24" to "",
    )

    fun of(key: String): String = values[key] ?: "$UNRECORDED($key)"
}
