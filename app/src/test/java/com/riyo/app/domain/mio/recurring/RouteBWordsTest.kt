package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Mio MB-2 T-18 (plan R5 section 3 and section 7): every visible Route B string comes from the RouteBWords table; the UNAPPROVED
 * set equals the plan's batch list exactly (62 items) plus BD-01, so no unlisted word ships; every approved entry equals its approved text;
 * the banned list holds over the table; no digit in a heading or button word.
 */
class RouteBWordsTest {
    private val batch: Set<String> = (
        listOf(33, 34, 35, 36) +                                                                       // S
            listOf(38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 51, 52, 53, 54, 55, 56, 57, 58, 59, 60, 61) + // P (no W-50)
            listOf(62, 63, 64, 65, 67, 68) + (70..85).toList() + (87..94).toList()                     // N (no W-66, W-69, W-86)
        ).map { "W-$it" }.toSet() + setOf("DR-01", "IN-1", "SL-07", "SL-09", "SL-14")

    /**
     * The batch with the one word the fix-and-screens re-check added (Master's choice, CHOICE_LOG, 29 Nov: "any new word stays
     * UNAPPROVED and goes in the batch"): BD-01, the Day's refusal on Add a payment once the Day is a text field (H-3, V-13). Was
     * theUnapprovedSetIsExactlyThePlansBatchOf62 with assertEquals(62, batch.size) and assertEquals(batch, RouteBWords.unapprovedIds);
     * the plan's 62 are checked exactly as before, and the 63rd is named.
     */
    private val batchWithBd01 = batch + "BD-01"

    @Test fun theUnapprovedSetIsExactlyThePlansBatchOf62_plusBD01() {
        assertEquals(57, batch.count { it.startsWith("W-") })
        assertEquals(62, batch.size)
        assertEquals(63, batchWithBd01.size)
        assertEquals(batchWithBd01, RouteBWords.unapprovedIds)
        assertEquals(RouteBWords.Status.UNAPPROVED, RouteBWords.ALL.single { it.id == "BD-01" }.status)
        assertEquals("Type a day such as 20 Nov, not after today.", RouteBWords.t("BD-01"))
        listOf("W-37", "W-50", "W-69", "W-86").forEach { id -> assertTrue("$id is not built", RouteBWords.ALL.none { it.id == id }) }
        // Negative controls: dropping one entry, or leaving BD-01 out, would make the sets differ.
        assertTrue(batchWithBd01 - "W-91" != RouteBWords.unapprovedIds)
        assertTrue(batch != RouteBWords.unapprovedIds)
    }

    @Test fun everyApprovedEntryEqualsItsApprovedText() {
        val approved = RouteBWords.ALL.filter { it.status == RouteBWords.Status.APPROVED }
        assertTrue("only W-01 to W-32 are cited as approved", approved.all { it.id.removePrefix("W-").toInt() in 1..32 })
        assertEquals(ShowAmounts.FIRST_USE, RouteBWords.t("W-02", "show")); assertEquals(ShowAmounts.FIRST_USE_HIDING, RouteBWords.t("W-02", "hide"))
        assertEquals(ShowAmounts.MASK, RouteBWords.t("W-03"))
        assertEquals(RecurringStrings.SECTION_SUBSCRIPTIONS, RouteBWords.t("W-04", "subscriptions")); assertEquals(RecurringStrings.SECTION_AUTOPAY, RouteBWords.t("W-04", "autopay"))
        assertEquals(com.riyo.app.domain.mio.MioNames.WORKSPACE, RouteBWords.t("W-05")); assertEquals(com.riyo.app.domain.mio.MioNames.HOME, RouteBWords.t("W-06"))
        val day = d(2026, 11, 23)
        assertEquals(RecurringStrings.expected(day, false), RouteBWords.fill("W-07", "day" to "23 Nov"))
        assertEquals(RecurringStrings.expected(day, true), RouteBWords.fillPart("W-07", "owner", "day" to "23 Nov"))
        assertEquals(RecurringStrings.announced(day), RouteBWords.fill("W-08", "day" to "23 Nov"))
        assertEquals(RecurringStrings.pending(day, 5), RouteBWords.fill("W-09", "day" to "23 Nov", "n" to "5"))
        assertEquals(RecurringStrings.notObserved("X"), RouteBWords.fill("W-10", "name" to "X"))
        assertEquals(RecurringStrings.amountChanged("X", "A", "B"), RouteBWords.fill("W-12", "name" to "X", "X" to "A", "Y" to "B"))
        assertEquals(RecurringStrings.afterCancelled("X", day), RouteBWords.fill("W-13", "name" to "X", "day" to "23 Nov"))
        assertEquals(RecurringStrings.noticeSeen(day), RouteBWords.fill("W-14", "day" to "23 Nov"))
        assertEquals(RecurringStrings.autopayActive("X"), RouteBWords.fill("W-15", "name" to "X"))
        assertEquals(RecurringStrings.autopayStatus(AutopayStatus.ACTIVE, day), RouteBWords.fillPart("W-16", "active", "day" to "23 Nov"))
        assertEquals(RecurringStrings.autopayStatus(AutopayStatus.INACTIVE, day), RouteBWords.fillPart("W-16", "off", "day" to "23 Nov"))
        assertEquals(RecurringStrings.autopayStatus(AutopayStatus.UNKNOWN, null), RouteBWords.t("W-16", "unknown"))
        assertEquals(RecurringStrings.autopaySuggestion("X", day), RouteBWords.fill("W-17", "name" to "X", "day" to "23 Nov"))
        assertEquals(RecurringStrings.question("X"), RouteBWords.fill("W-18", "name" to "X"))
        assertEquals(listOf(RecurringStrings.ANSWER_CANCELLED, RecurringStrings.ANSWER_STILL, RecurringStrings.ANSWER_NOT_SURE),
            listOf(RouteBWords.t("W-19", "cancelled"), RouteBWords.t("W-19", "still"), RouteBWords.t("W-19", "unsure")))
        assertEquals(RecurringStrings.removeNow("X"), RouteBWords.fillPart("W-20", "question", "name" to "X"))
        assertEquals(listOf(RecurringStrings.REMOVE, RecurringStrings.KEEP_AS_CANCELLED, RecurringStrings.SECTION_CANCELLED),
            listOf(RouteBWords.t("W-20", "remove"), RouteBWords.t("W-20", "keep"), RouteBWords.t("W-20", "cancelled")))
        assertEquals(RecurringStrings.NOT_ENOUGH_HISTORY, RouteBWords.t("W-21"))
        assertEquals(RecurringStrings.NOT_WATCHING, RouteBWords.t("W-22"))
        assertEquals(listOf(RecurringStrings.MAY_INCLUDE_DUPLICATE, RecurringStrings.FITS_MORE_THAN_ONE, RecurringStrings.YOU_ADDED_THIS),
            listOf(RouteBWords.t("W-23", "duplicate"), RouteBWords.t("W-23", "fits"), RouteBWords.t("W-23", "added")))
        assertEquals(RecurringStrings.KEPT_BECAUSE, RouteBWords.t("W-24"))
        assertEquals(RecurringStrings.CANNOT_ACT, RouteBWords.t("W-25"))
        assertEquals(RecurringStrings.noHolidayCalendar(5), RouteBWords.fill("W-26", "n" to "5"))
        assertEquals(RecurringStrings.keptBackTo(day, day), RouteBWords.fill("W-27", "day" to "23 Nov"))
    }

    @Test fun theWordsReadAsTheSpecificationWritesThem_spotChecks() {
        assertEquals("Did you cancel this subscription?", RouteBWords.t("W-62"))
        assertEquals("AutoPay 2 of 3", RecurringStrings.hiddenAutopay(2, 3))
        assertEquals("Subscription 2 of 3", RecurringStrings.hiddenSubscription(2, 3))
        assertEquals("You've reached 50 kept records. Remove one to add another.", RouteBWords.fill("W-46", "n" to "50"))
        assertEquals("Riyo can't yet tell which days it was watching, so it doesn't ask about payments that haven't appeared.", RecurringStrings.SLOT_INERT)
        assertEquals("To change the name or amount, go back and turn on Show amounts.", RouteBWords.t("DR-01"))
        assertEquals("All stored notifications are permanently deleted from this phone. Rules and learning are kept.", RouteBWords.t("W-92"))
        assertEquals(RouteBWords.t("W-91"), RecurringStrings.REMOVE_ALL_NOTE)
        assertTrue(RouteBWords.t("W-91").contains("Your \"Not a subscription\" and \"Not an AutoPay\" answers are kept."))
    }

    @Test fun theBannedListHoldsOverTheTable_andNoHeadingOrButtonCarriesADigit() {
        // The banned list of RecurringScansTest.kt:34-35, over the table too.
        val banned = listOf("forgot", "forgotten", "wasting", "waste", "too many", "too much", "overpaying", "still paying", "cancel now", "you should", "you could save",
            "save money", "cheaper", "will debit", "will be debited", "will be charged", "will charge", "charged you", "missed", "failed", "mio centre", "price", "increase")
        val hits = RouteBWords.ALL.flatMap { w -> banned.filter { w.text.lowercase().contains(it) }.map { "${w.id}: $it" } }
        assertTrue("banned wording: $hits", hits.isEmpty())
        val headingsAndButtons = listOf("W-04", "W-06", "W-39", "W-40", "W-41", "W-42", "W-43", "W-44", "W-47", "W-49", "W-72", "W-77", "W-90")
        val digits = RouteBWords.ALL.filter { it.id in headingsAndButtons }.filter { w -> w.text.any(Char::isDigit) }
        assertTrue("a heading or button carries a digit: $digits", digits.isEmpty())
        assertTrue(RouteBWords.t("W-78", "title").none(Char::isDigit))
    }

    /** Every visible string on a Route B screen comes from the table: the screen files hold no word literal of their own. */
    @Test fun theScreenFilesHoldNoWordLiteral() {
        val ui = listOf(File("src/main/java/com/riyo/app/ui/mio/recurring"), File("app/src/main/java/com/riyo/app/ui/mio/recurring")).first { it.isDirectory }
        val literal = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"")
        val files = listOf("RecurringScreens.kt", "MioHomeScreen.kt", "RecurringSheets.kt", "RecurringForms.kt").map { File(ui, it) }
        files.forEach { assertTrue("${it.name} exists", it.isFile) }
        // Allowed, with templates removed: keys, test tags and part names (lowercase words and hyphens), the table's own ids (the
        // words are looked up by id), separators, and W-50 (not shown on Route B after OQ-5 a; kept only because
        // A22R2AddendumTest.kt:181 names it).
        val allowed = setOf("\" · \"", "\"\"", "\"Not matched\"", "\".\"")
        val ids = RouteBWords.ALL.map { "\"${it.id}\"" }.toSet()
        val hits = files.flatMap { f ->
            f.readLines().filter { l -> val t = l.trimStart(); !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") }
                .flatMap { l -> literal.findAll(l).map { it.value }.toList() }
                .map { lit -> lit.replace(Regex("""\$\{[^}]*\}"""), "").replace(Regex("""\$[a-zA-Z]+"""), "") }
                .filter { lit -> lit !in allowed && lit !in ids && !Regex("^\"[a-z0-9-]*\"$").matches(lit) }
                .map { "${f.name}: $it" }
        }
        assertTrue("word literals outside RouteBWords: $hits", hits.isEmpty())
    }
}
