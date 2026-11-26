package com.riyo.app.ui.people

/**
 * The new words of signed RIO Amendment B, labels part, on the person page. Each was APPROVED BY NAME by the owner, exactly
 * as written here, in the B labels phase 0 dialog of 26 Nov 2026 (W-1 to W-4 and W-7; recorded by Master in
 * OWNER_DIALOG_ANSWERS_BLABELS_2026-11-26.md). The Privacy Center words (W-5b) live in PrivacyCenterScreen.kt; the data
 * inventory text (W-6) in DataInventory.kt. No other new word is shown by the labels build.
 */
internal object RioLabelWords {
    /** W-1: the add field's label once the person has 1 or 2 labels. */
    const val ADD_ANOTHER = "Add another label"   // owner-approved wording 26 Nov 2026 (B labels phase 0 dialog)
    /** W-2: the button beside each saved label. */
    const val REMOVE = "Remove"   // owner-approved wording 26 Nov 2026 (B labels phase 0 dialog)
    /** W-3: the line under the labels. */
    const val CAP = "Up to 3 labels, shown in the order you added them."   // owner-approved wording 26 Nov 2026 (B labels phase 0 dialog)
    /** W-4: clause (7) and Q-B1, once, under the label field (owner MQ-5). */
    const val KEYBOARD = "Riyo asks your keyboard not to learn what you type in your labels and context. Some keyboards may not follow this."   // owner-approved wording 26 Nov 2026 (B labels phase 0 dialog)
    /** W-7: between labels in the person page's header (the order added). */
    const val SEPARATOR = ", "   // owner-approved wording 26 Nov 2026 (B labels phase 0 dialog)

    /** The header line: the labels in the order added, or null when there are none. */
    fun header(labels: List<String>): String? = labels.takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR)

    val ALL: List<String> = listOf(ADD_ANOTHER, REMOVE, CAP, KEYBOARD, SEPARATOR)
}
