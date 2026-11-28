package com.riyo.app.ui.people

/**
 * Signed RIO Amendment A (circles): every word the circles screens show or speak, in one place (circles phase 0 R4, section 6).
 * This file names no relationship context and no label, and takes plain strings only.
 *
 * Three kinds of line, each marked:
 * - "owner-approved wording (L2492 item 5, Q-09)": the owner's 12 approved circle words, used unchanged (the thirteenth, the
 *   drawing chooser, is not shown: drawings come later).
 * - "owner-approved wording (R5 line, L2498 item 3)": the R5 picture's spoken labels (W-C05 to W-C09), word for word.
 * - "DRAFT wording, not yet approved by name": the plan's draft words (W-C01 to W-C04, W-C10 to W-C38), built as drafted for the
 *   owner's batched words approval (circles line A). Any change the owner makes is a change here and in RioCirclesScanTest.
 */
internal object RioCircleWords {
    // ------------------------------------------------------------------ approved by name (L2492 item 5, Q-09)
    const val RIO_CIRCLE = "RIO Circle" // owner-approved wording (L2492 item 5, Q-09)
    const val PLUS = "+" // owner-approved wording (L2492 item 5, Q-09)
    const val AND_MORE_PEOPLE = ", and more people" // owner-approved wording (L2492 item 5, Q-09): the "+", spoken
    const val PLACED_A_TO_Z = "Placed A to Z. Position and arc mean nothing." // owner-approved wording (L2492 item 5, Q-09)
    const val PLACED_WHERE_YOU_PUT_THEM = "Placed where you put them. Position and arc mean nothing." // owner-approved wording (L2492 item 5, Q-09)
    const val SHOW_AS_A_LIST = "Show as a list" // owner-approved wording (L2492 item 5, Q-09)
    const val MAKE_A_CIRCLE = "Make a circle" // owner-approved wording (L2492 item 5, Q-09)
    const val FREE_PLACE = "Free place" // owner-approved wording (L2492 item 5, Q-09)
    const val MOVE = "Move" // owner-approved wording (L2492 item 5, Q-09)
    const val MOVE_LINE = "Choose a free place for this circle in the picture." // owner-approved wording (L2492 item 5, Q-09)
    const val NOT_AVAILABLE = "Not available: every place in the picture is taken." // owner-approved wording (L2492 item 5, Q-09)
    const val MORE_THAN_PLACES = "There are more circles than places in the picture, so they show as a list, A to Z." // owner-approved wording (L2492 item 5, Q-09)
    const val YOUR_CIRCLES = "Your circles" // owner-approved wording (L2492 item 5, Q-09)

    /** The join between names in W-C05, W-C06, W-C14 and W-C35 ("joined ", ""). */
    const val SEPARATOR = ", "

    // ------------------------------------------------------------------ approved by the R5 line (L2498 item 3): W-C05 to W-C09

    /** W-C05 and, once any circle has a place of its own, W-C06: the picture's spoken group label, circles A to Z whatever their places. */
    fun group(circlesAToZ: List<String>, placedByYou: Boolean): String {
        val names = circlesAToZ.joinToString(SEPARATOR)
        return if (placedByYou) "RIO Circle picture. Circles A to Z: $names. Placed where you put them. Position and arc mean nothing." // owner-approved wording (R5 line, L2498 item 3; W-C06)
        else "RIO Circle picture. Circles A to Z: $names. Position and arc mean nothing." // owner-approved wording (R5 line, L2498 item 3; W-C05)
    }

    /**
     * A circle mark, spoken: W-C07 (one shown), W-C08 (two), W-C09 (two and the "+"); nobody shown: W-C10. [shownAToZ] are the
     * names of the shown members A to Z; [more] is true exactly when the "+" is drawn.
     */
    fun mark(circle: String, shownAToZ: List<String>, more: Boolean): String {
        val first = shownAToZ.firstOrNull() ?: return opens(circle)
        val second = shownAToZ.getOrNull(1) ?: return "$circle. Shows $first. Opens its people, A to Z." // owner-approved wording (R5 line, L2498 item 3; W-C07)
        return if (more) "$circle. Shows $first and $second, and more people. Opens its people, A to Z." // owner-approved wording (R5 line, L2498 item 3; W-C09)
        else "$circle. Shows $first and $second. Opens its people, A to Z." // owner-approved wording (R5 line, L2498 item 3; W-C08)
    }

    // ------------------------------------------------------------------ DRAFT, not yet approved by name (circles line A)

    /** W-C01: the move bar. */
    fun moving(circle: String): String = "Moving $circle. Tap a free place." // DRAFT wording, not yet approved by name (W-C01)
    const val MOVE_BAR_LINE = "Only you move a circle. Its place means nothing." // DRAFT wording, not yet approved by name (W-C02)
    const val CANCEL = "Cancel" // DRAFT wording, not yet approved by name (W-C03)
    const val DONE = "Done" // DRAFT wording, not yet approved by name (W-C04)

    /** W-C10: a circle with nobody shown (a mark, a list row, a search row), and a circle on a person's page, spoken. */
    fun opens(circle: String): String = "$circle. Opens its people, A to Z." // DRAFT wording, not yet approved by name (W-C10)

    const val CIRCLES = "Circles" // DRAFT wording, not yet approved by name (W-C11)
    const val ONLY_FOR_ORGANISING = "Circles are only for organising. Their order, size and place mean nothing." // DRAFT wording, not yet approved by name (W-C12)
    const val LIST_FOOT = "Circles A to Z, whatever their place in the picture. People in each circle A to Z." // DRAFT wording, not yet approved by name (W-C13)

    /** W-C14: a row of the Circles list (and of the more-than-six list), spoken; nobody shown: W-C10. */
    fun listRow(circle: String, shownAToZ: List<String>): String =
        if (shownAToZ.isEmpty()) opens(circle) else "$circle, ${shownAToZ.joinToString(SEPARATOR)}. Opens its people, A to Z." // DRAFT wording, not yet approved by name (W-C14)

    /** W-C15: the top bar's back arrow (the N-03 word A-43, for these screens). */
    const val BACK = RioPeopleWords.BACK_SPOKEN

    fun peopleIn(circle: String): String = "People in $circle" // DRAFT wording, not yet approved by name (W-C16)
    const val LISTED_A_TO_Z = "Listed A to Z." // DRAFT wording, not yet approved by name (W-C17)
    const val ADD_OR_REMOVE = "Add or remove people" // DRAFT wording, not yet approved by name (W-C18)
    const val RENAME = "Rename" // DRAFT wording, not yet approved by name (W-C19)
    const val DELETE_CIRCLE = "Delete circle" // DRAFT wording, not yet approved by name (W-C20)
    const val PEOPLE_STAY = "The people in it stay in Riyo." // DRAFT wording, not yet approved by name (W-C21)
    fun whoIsIn(circle: String): String = "Who is in $circle" // DRAFT wording, not yet approved by name (W-C22)
    const val PICKER_LINE = "Everyone A to Z. Tick to add, untick to remove. Riyo never suggests anyone." // DRAFT wording, not yet approved by name (W-C23)
    fun deleteTitle(circle: String): String = "Delete $circle?" // DRAFT wording, not yet approved by name (W-C24)
    const val KEEP = "Keep" // DRAFT wording, not yet approved by name (W-C25)
    const val DELETE = "Delete" // DRAFT wording, not yet approved by name (W-C25)
    fun renameTitle(circle: String): String = "Rename $circle" // DRAFT wording, not yet approved by name (W-C26)
    /** W-C27, W-C28: the N-03 words A-31 and A-32, for this screen. */
    const val NAME = RioPeopleWords.NAME_FIELD
    const val UP_TO_40 = RioPeopleWords.NAME_CAP
    const val KEYBOARD = "Riyo asks your keyboard not to learn the circle names you type. Some keyboards may not follow this." // DRAFT wording, not yet approved by name (W-C29)
    const val SAVE = "Save" // DRAFT wording, not yet approved by name (W-C30)
    const val ADD_TO_A_CIRCLE = "+ Add to a circle" // DRAFT wording, not yet approved by name (W-C31)
    fun circlesFor(name: String): String = "Circles for $name" // DRAFT wording, not yet approved by name (W-C31)
    fun circlesForLine(name: String): String = "Tick the circles you want $name in. Riyo never adds or removes anyone." // DRAFT wording, not yet approved by name (W-C31)

    /** W-C35: a circle result in People search, spoken (the W-C14 form, listed for this screen); nobody shown: W-C10. */
    fun searchRow(circle: String, shownAToZ: List<String>): String =
        if (shownAToZ.isEmpty()) opens(circle) else "$circle, ${shownAToZ.joinToString(SEPARATOR)}. Opens its people, A to Z." // DRAFT wording, not yet approved by name (W-C35)

    /** W-C36 (Q9 (a), Master's recorded choice for the build): the "Your circles" row on RIO Home, spoken. */
    const val YOUR_CIRCLES_SPOKEN = "Your circles. Opens your circles, A to Z." // DRAFT wording, not yet approved by name (W-C36)
    const val SAVE_FAILED = "Couldn't save this change. Nothing was changed. Try again." // DRAFT wording, not yet approved by name (W-C37)
    const val DELETE_FAILED = "Couldn't delete this circle. Nothing was changed. Try again." // DRAFT wording, not yet approved by name (W-C38)

    /** Every literal word above, for the words test (ids in RioCirclesScanTest). */
    val CONSTANTS: List<String> = listOf(RIO_CIRCLE, PLUS, AND_MORE_PEOPLE, PLACED_A_TO_Z, PLACED_WHERE_YOU_PUT_THEM, SHOW_AS_A_LIST, MAKE_A_CIRCLE,
        FREE_PLACE, MOVE, MOVE_LINE, NOT_AVAILABLE, MORE_THAN_PLACES, YOUR_CIRCLES, MOVE_BAR_LINE, CANCEL, DONE, CIRCLES, ONLY_FOR_ORGANISING,
        LIST_FOOT, LISTED_A_TO_Z, ADD_OR_REMOVE, RENAME, DELETE_CIRCLE, PEOPLE_STAY, PICKER_LINE, KEEP, DELETE, KEYBOARD, SAVE, ADD_TO_A_CIRCLE,
        YOUR_CIRCLES_SPOKEN, SAVE_FAILED, DELETE_FAILED)
}
