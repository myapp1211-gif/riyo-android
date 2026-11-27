package com.riyo.app.ui.lio

import com.riyo.app.domain.lio.Cadence

/**
 * Signed Lio Stage 1A R7: every new visible word and every new spoken label, exactly as approved, each marked with its
 * approval. "sheet row N" = STAGE1A_WORDING_SHEET_R7 (sha256 550d756e...), approved by name on 26 Nov 2026 (row 26 by the signed
 * R7 sign line); "OD-14" = the owner's approved placement (27 Nov dialog); "G3" = the redrawn designs approved by name on 27 Nov
 * 2026 (formats in WORDING_CHECK.md, labels in ACCESSIBILITY.md); "LINE1" = the owner's Stage 1A wording line of 27 Nov 2026.
 * Every word here is approved. A word that is not in this file does not ship in Stage 1A.
 */
object LioCentreWords {
    const val EXPERIENCE_BOOK = "Experience Book" // approved: sheet row 5 (W-N01)
    const val PERIOD = "Period" // approved: sheet row 25 (W-N25)
    const val MONTHLY = "Monthly" // approved: sheet row 6 (W-N02)
    const val THREE_MONTHS = "3 months" // approved: sheet row 6 (W-N02)
    const val SIX_MONTHS = "6 months" // approved: sheet row 6 (W-N02)
    const val NINE_MONTHS = "9 months" // approved: sheet row 6 (W-N02)
    const val YEARLY = "Yearly" // approved: sheet row 6 (W-N02)
    const val CHOOSE_DATES = "Choose dates" // approved: sheet row 6 (W-N02)
    const val SHOW_FINISHED = "Show finished periods" // approved: sheet row 7 (W-N03)
    const val SHOW_FINISHED_HELP = "Off unless you turn it on. A finished period shows here the next time you open Lio." // approved: sheet row 7 (W-N03)
    const val START_MONTH = "Start month" // approved: sheet row 8 (W-N04)
    const val FALLBACK = "Time zone used for older Moments" // approved: sheet row 9 (W-N05)
    const val FALLBACK_HELP = "Only for Moments saved without their own time zone. It changes only if you change it here." // approved: sheet row 9 (W-N05)
    const val READY_BEFORE = "Your " // approved: sheet row 10 (W-N06), "Your <period> book is ready."
    const val READY_AFTER = " book is ready." // approved: sheet row 10 (W-N06), "Your <period> book is ready."
    const val STAR = "Star" // approved: sheet row 11 (W-N07)
    const val REMOVE_STAR = "Remove star" // approved: sheet row 11 (W-N07)
    const val LEAVE_OUT = "Leave out of this book" // approved: sheet row 12 (W-N08)
    const val BRING_BACK = "Bring back" // approved: sheet row 12 (W-N08)
    const val LEFT_OUT_EARLIER = "Left out of earlier books" // approved: sheet row 13 (W-N09)
    const val DELETE = "Delete" // approved: sheet row 13 (W-N09), row 24 (W-N24); the collection menu item: OD-14
    const val COLLECTIONS = "Collections" // approved: sheet row 14 (W-N14); the Moment sheet label: OD-14
    const val NEW_COLLECTION = "New collection" // approved: sheet row 14 (W-N14)
    const val NAME = "Name" // approved: sheet row 14 (W-N14)
    const val RENAME = "Rename" // approved: sheet row 14 (W-N14); the rename dialog title: OD-14
    const val ADD_TO_COLLECTION = "Add to collection" // approved: sheet row 14 (W-N14)
    const val REMOVE_FROM_COLLECTION = "Remove from this collection" // approved: sheet row 14 (W-N14)
    const val NAME_WARNING = "Names are shown as you type them and aren't anonymised. Avoid putting sensitive personal details in a name." // approved: sheet row 15 (W-N15)
    const val DELETE_COLLECTION_TITLE = "Delete this collection?" // approved: sheet row 16, variant b (W-N16)
    const val DELETE_COLLECTION_BODY = "This removes the collection only. Your Moments stay." // approved: sheet row 16, variant b (W-N16)
    const val FORGET_ONE_TITLE = "Forget this Moment?" // approved: sheet row 17 (W-N17)
    const val FORGET_ONE_BODY = "It also leaves any collections it's in and loses its star and any left-out marks. You can undo this right after." // approved: sheet row 17 (W-N17)
    const val KEPT = "Kept until you delete it." // approved: sheet row 18 (W-N18)
    const val FORGET_ALL_BODY = "Every remembered moment, including the ones you logged, and its links to people, your place and activity labels, every possible moment, your muted places, your collections, your stars and your left-out marks are deleted from this phone; the people themselves stay." // approved: sheet row 22 (W-N22)
    const val FORGET = "Forget" // approved: sheet row 23 (W-N23)
    const val CANCEL = "Cancel" // approved: sheet rows 23, 24 and 26 (W-N23, W-N24, W-N26)
    const val SAVE = "Save" // approved: sheet row 26 (W-N26), signed R7 sign line
    const val JOIN = " to " // approved: LINE1, "to" as the joining word for 3, 6, 9-month and yearly books

    // ---------------------------------------------------------------- spoken labels (G3, ACCESSIBILITY.md section 1 and its custom actions)
    const val STARRED_ONLY = "Starred only" // approved: G3 label row 8 (OD-06)
    const val CHANGE_DATES = "Change dates" // approved: G3 label row 21
    const val MORE_OPTIONS = "More options" // approved: G3 label row 34
    const val CLOSE_SELECTION = "Close selection" // approved: G3 label row 41
    const val MOVE_UP = "Move up" // approved: G3 custom action
    const val MOVE_DOWN = "Move down" // approved: G3 custom action
    const val SELECT = "Select" // approved: G3 custom action
    const val COLLECTION_SUFFIX = ", collection" // approved: G3 label rows 14 and 24, "{collection name}, collection"
    const val ALREADY_IN = ", already in it" // approved: G3 label row 39, "{collection name}[, already in it]"
    const val LEFT_OUT_SUFFIX = ", left out of this book" // approved: G3 label row 22, "{Moment title}, left out of this book"
    const val STARRED_SUFFIX = ", starred" // approved: G3 label row 9, "[, starred]"
    const val DELETE_MARK_ON = "Delete the left-out mark on " // approved: G3 label row 30, "Delete the left-out mark on {Moment title}, {dates}"

    /** Every word above, so a test can hold each one to its approval mark. */
    val ALL: List<String> = listOf(EXPERIENCE_BOOK, PERIOD, MONTHLY, THREE_MONTHS, SIX_MONTHS, NINE_MONTHS, YEARLY, CHOOSE_DATES, SHOW_FINISHED,
        SHOW_FINISHED_HELP, START_MONTH, FALLBACK, FALLBACK_HELP, READY_BEFORE, READY_AFTER, STAR, REMOVE_STAR, LEAVE_OUT, BRING_BACK, LEFT_OUT_EARLIER,
        DELETE, COLLECTIONS, NEW_COLLECTION, NAME, RENAME, ADD_TO_COLLECTION, REMOVE_FROM_COLLECTION, NAME_WARNING, DELETE_COLLECTION_TITLE,
        DELETE_COLLECTION_BODY, FORGET_ONE_TITLE, FORGET_ONE_BODY, KEPT, FORGET_ALL_BODY, FORGET, CANCEL, SAVE, JOIN, STARRED_ONLY, CHANGE_DATES,
        MORE_OPTIONS, CLOSE_SELECTION, MOVE_UP, MOVE_DOWN, SELECT, COLLECTION_SUFFIX, ALREADY_IN, LEFT_OUT_SUFFIX, STARRED_SUFFIX, DELETE_MARK_ON)

    /** Row 6, by period. */
    fun cadence(c: Cadence): String = when (c) {
        Cadence.MONTHLY -> MONTHLY; Cadence.THREE_MONTHS -> THREE_MONTHS; Cadence.SIX_MONTHS -> SIX_MONTHS
        Cadence.NINE_MONTHS -> NINE_MONTHS; Cadence.YEARLY -> YEARLY
    }

    /** W-N06 with its fill (G3 for one month; LINE1 for longer periods). */
    fun ready(periodName: String): String = READY_BEFORE + periodName + READY_AFTER
}
