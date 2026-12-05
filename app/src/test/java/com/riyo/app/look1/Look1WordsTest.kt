package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoViewModels
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.screens.SettingsScreen
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** N10 (plan R3; f.2, f.1): the Settings words, and no other wording change. */
class Look1WordsTest {
    private val newLine = "Light, dark, or follow your phone"
    private val oldLine = "Warm light, deep-teal dark, or follow your phone"

    @Test fun settingsTheThemeLine_readsTheApprovedWords_once_andTheOldLineIsGone() {
        val settings = Look1Source.src("ui/screens/SettingsScreen.kt")
        assertEquals(1, Regex(Regex.escape("Text(\"$newLine\", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)")).findAll(settings).count())
        Look1Source.main.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { assertTrue("${it.name} keeps the old Theme line", !it.readText().contains(oldLine)) }
        // Dio's own link title is a different sentence and stays.
        assertTrue(Look1Source.src("ui/dio/freeze/screens/apps/DioAppsModel.kt").contains("Light, dark or follow your phone, in Settings"))
    }

    /**
     * The set of string literals in src/main equals the one recorded at 180a4dcd, minus the old Theme line, plus the new one, plus
     * only the non-shown semantics key names this build lists. BuildConfigInfo's VERSION literal is left out on both sides
     * (build condition 1, M-1 form (a)): BuildConfigInfoTest and the version pins hold the version. Later builds that add or
     * change a src/main literal restate this recorded set in their own pins.
     */
    /** Restated in the circles build (0.64.0/128; circles phase 0 R4 under the owner's standing build delegation; the Look 1 'later builds restate' item N10): every src/main literal circles adds, written out (90) */
    private val circlesAdded: Set<String> = setOf(
        "\$circle, \${shownAToZ.joinToString(SEPARATOR)}. Opens its people, A to Z.",
        "\$circle. Opens its people, A to Z.",
        "\$circle. Shows \$first and \$second, and more people. Opens its people, A to Z.",
        "\$circle. Shows \$first and \$second. Opens its people, A to Z.",
        "\$circle. Shows \$first. Opens its people, A to Z.",
        "(SELECT COUNT(*) FROM relationship_suggestion_suppressions WHERE personUid = :uid) + ",
        "(SELECT COUNT(*) FROM rio_circle_members WHERE personUid = :uid)",
        "+ Add to a circle",
        ", and more people",
        "Add or remove people",
        "CREATE INDEX IF NOT EXISTS `index_rio_circle_members_personUid` ON `rio_circle_members` (`personUid`)",
        "CREATE TABLE IF NOT EXISTS `rio_circle_members` (`circleUid` TEXT NOT NULL, `personUid` TEXT NOT NULL, PRIMARY KEY(`circleUid`, `personUid`))",
        "CREATE TABLE IF NOT EXISTS `rio_circles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL DEFAULT '', ",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_place` ON `rio_circles` (`place`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_rio_circles_uid` ON `rio_circles` (`uid`)",
        "Choose a free place for this circle in the picture.",
        "Circles",
        "Circles A to Z, whatever their place in the picture. People in each circle A to Z.",
        "Circles are only for organising. Their order, size and place mean nothing.",
        "Circles for \$name",
        "Couldn't delete this circle. Nothing was changed. Try again.",
        "Couldn't save this change. Nothing was changed. Try again.",
        "DELETE FROM rio_circle_members",
        "DELETE FROM rio_circle_members WHERE circleUid = :circleUid",
        "DELETE FROM rio_circle_members WHERE circleUid = :circleUid AND personUid = :personUid",
        "DELETE FROM rio_circle_members WHERE personUid = :personUid",
        "DELETE FROM rio_circles WHERE uid = :uid",
        "Delete \$circle?",
        "Delete circle",
        "Everyone A to Z. Tick to add, untick to remove. Riyo never suggests anyone.",
        "Free place",
        "Listed A to Z.",
        "M12 11v5.5M12 7.8v.4",
        "M12 5v14M5 12h14",
        "M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0",
        "M3.8 10.2a11.6 11.6 0 0 1 16.4 0",
        "M6.9 13.4a7.2 7.2 0 0 1 10.2 0",
        "M9.9 16.5a3 3 0 0 1 4.2 0",
        "Make a circle",
        "Moving \$circle. Tap a free place.",
        "Not available: every place in the picture is taken.",
        "Only you move a circle. Its place means nothing.",
        "People in \$circle",
        "Placed A to Z. Position and arc mean nothing.",
        "Placed where you put them. Position and arc mean nothing.",
        "Plus what you add yourself: Moments, labels, collections and the people you link in Lio, people and remembered dates (a name, up to 3 labels and the relationship context you write, the date), your circles (the name you give each, who is in it and, if you move it, its place in the RIO Circle picture), the subscriptions and AutoPay records you keep, goals and experiments you chose, your intentions and Rituals, Mirror notes, and your name and birth date if you gave them. Riyo also keeps counts and times worked out from how you use your phone and, with your permission, steps from Health Connect. Riyo copies no phone numbers, email addresses or photos from your contacts. All of it stays on this phone.",
        "RIO Circle",
        "RIO Circle picture. Circles A to Z: \$names. Placed where you put them. Position and arc mean nothing.",
        "RIO Circle picture. Circles A to Z: \$names. Position and arc mean nothing.",
        "RIO: who you put in each circle (by the Core Person uid); removed with the person, by Clear people and moments, when you take them out, or with the circle",
        "RIO: your circles: the name you typed and, if you moved it, its place in the RIO Circle picture (a layout choice only, never an order or a meaning); kept, empty, by Clear people and moments; removed by you or by Erase Everything",
        "Rename \$circle",
        "Riyo asks your keyboard not to learn the circle names you type. Some keyboards may not follow this.",
        "RiyoDatabase.kt:RiyoDatabase::class.java, name)",
        "SELECT * FROM rio_circle_members",
        "SELECT * FROM rio_circles",
        "SELECT * FROM rio_circles WHERE place = :place",
        "SELECT * FROM rio_circles WHERE uid = :uid",
        "SELECT COUNT(*) FROM rio_circle_members WHERE circleUid = :circleUid AND personUid = :personUid",
        "Show as a list",
        "The people in it stay in Riyo.",
        "There are more circles than places in the picture, so they show as a list, A to Z.",
        "Tick the circles you want \$name in. Riyo never adds or removes anyone.",
        "UPDATE rio_circles SET name = :name, updatedAt = :now WHERE uid = :uid",
        "UPDATE rio_circles SET place = :place, updatedAt = :now WHERE uid = :uid",
        "Who is in \$circle",
        "Your circles",
        "Your circles. Opens your circles, A to Z.",
        "`name` TEXT NOT NULL, `place` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "circleUid",
        "rio-circle",
        "rio-circle-cancel-drawn",
        "rio-circle-chip-\$uid",
        "rio-circle-delete",
        "rio-circle-done-drawn",
        "rio-circle-emblem",
        "rio-circle-free-\$place",
        "rio-circle-make-drawn",
        "rio-circle-mark-\$uid",
        "rio-circle-move",
        "rio-circle-name",
        "rio-circle-picture",
        "rio-circle-row-\$uid",
        "rio-circle-show-list-drawn",
        "rio-circles-entry",
        "rio/circles",
        "rio/circles/\$uid",
        "rio/circles/{circleUid}",
        "rio_circle_members",
        "rio_circles",
    )
    /** Restated in the circles build: the src/main literals circles replaces (3): the Privacy Center paragraph before W-C32, referencesTo's last line before the circles count, and the data inventory's code token for the database builder line */
    private val circlesRemoved: Set<String> = setOf(
        "(SELECT COUNT(*) FROM relationship_suggestion_suppressions WHERE personUid = :uid)",
        "Plus what you add yourself: Moments, labels, collections and the people you link in Lio, people and remembered dates (a name, up to 3 labels and the relationship context you write, the date), the subscriptions and AutoPay records you keep, goals and experiments you chose, your intentions and Rituals, Mirror notes, and your name and birth date if you gave them. Riyo also keeps counts and times worked out from how you use your phone and, with your permission, steps from Health Connect. Riyo copies no phone numbers, email addresses or photos from your contacts. All of it stays on this phone.",
        "RiyoDatabase.kt:NAME",
    )

    /**
     * Restated in the MB-2 build (0.64.1/129; MB-2 phase 0 R5, under the owner's standing build delegation (Master's pin P-22 of the MB-2 plan); the
     * Look 1 'later builds restate' item N10): every src/main literal MB-2 adds (232) and replaces (22), written out. Generated
     * against the circles tip 7aa1b6e6 with a port of Look1Source.literals(). The additions are the Route B words (RouteBWords: texts,
     * ids and part names), the Mio route patterns and the keys; the replacements are the counted forms, REMOVE_ALL_NOTE's old text,
     * the cancellation-wording pattern, the four-sentence D8 note and Delete history's counted line.
     * Regenerated for the fix-and-screens re-check (Master's choices, CHOICE_LOG, 29 Nov; was 225 added and 21 replaced): it adds
     * BD-01 and its words, the Detail's four test tags, the "lines" key and the cap line's number template; it no longer adds
     * the "kept-loading" key; and the history row key "h-$i" is replaced.
     */
    private val mb2Added: Set<String> = setOf(
        "\$total",
        "\${config.maxRecords}",
        "\${w.max}",
        "/edit",
        "/payment",
        "?from=",
        "A name can't contain @.",
        "A payment from {name} appeared on {day} after you marked it cancelled.",
        "A subscription you mark cancelled and keep stays, with its payments, until you remove it.",
        "Add a name to keep this record.",
        "Add the amount you pay.",
        "All stored notifications are permanently deleted from this phone. Rules and learning are kept.",
        "An AutoPay alert was seen on {day}. Riyo hasn't seen the payment itself.",
        "Announced in an alert on ",
        "Announced in an alert on {day}",
        "Another shop {n}: Not enough history kept to tell.",
        "AutoPay status",
        "AutoPay {n} of {N}",
        "AutoPay: Active (you confirmed {day})",
        "AutoPay: Turned off (you said {day})",
        "AutoPays you keep",
        "BD-01",
        "Change AutoPay status",
        "DR-01",
        "Deleting",
        "Did you cancel this subscription?",
        "Did you cancel your {name} subscription?",
        "Edit name, amount or how often",
        "Expected around {day}",
        "Expected around {day} (based on what you said)",
        "Expected around {day}. Riyo waits {n} days before it asks.",
        "How often",
        "IN-1",
        "Keep {name} in your AutoPay list?",
        "Keep {name} in your Subscriptions?",
        "Last AutoPay alert seen {day}",
        "Last payment {day}",
        "Looks {interval}, from the payments you've kept",
        "Nothing was deleted. Riyo couldn't finish, so everything is as it was.",
        "Opening your records…",
        "Opens the record.",
        "Payments in another currency are not tracked.",
        "Possible AutoPay {n} of {N}",
        "Possible AutoPays",
        "Possible subscription {n} of {N}",
        "Possible subscriptions",
        "RecurringViewModel.suggestions",
        "Remove all",
        "Remove {name} from your list now?",
        "Remove {name}? Its kept payments are deleted too. This can't be undone, and Riyo may suggest it again later.",
        "Riyo can only suggest what it has seen in alerts it still keeps. To match payments with your list, Riyo matches shop names after ignoring letter case and trimming or collapsing whitespace. Punctuation and company suffixes must match. Riyo has no list of well-known shop names and does not check who a shop is, so it may miss a payment or show the same shop twice when an alert writes its name differently. A monthly subscription often needs you to add it, and you can add its payments by hand.",
        "Riyo can't match new payments to this record by name",
        "Riyo can't yet tell which days it was watching, so it doesn't ask about payments that haven't appeared.",
        "Riyo couldn't check the alerts it keeps just now, so no suggestions are shown. That doesn't mean there are none.",
        "Riyo couldn't remove these records. Nothing was deleted.",
        "Riyo couldn't remove this. Nothing was deleted.",
        "Riyo couldn't save this. Nothing was changed.",
        "Riyo doesn't know bank holidays, so it waits {n} days before it asks.",
        "Riyo keeps payments back to {day}",
        "Riyo saw an alert that mentions AutoPay for this shop on {day}.",
        "Riyo saw an alert that mentions AutoPay for this shop on {day}. Is this an active AutoPay?",
        "Riyo saw an alert that mentions AutoPay for {name} on {day}. Is this an active AutoPay?",
        "Riyo saw payments to this shop about a {interval} apart. Keep it in your Subscriptions?",
        "Riyo saw payments to this shop on {days}, about a {interval} apart.",
        "Riyo saw payments to {name} about a {interval} apart. Keep it in your Subscriptions?",
        "Riyo's suggestion",
        "Route B word \$id/\$part is not in the table",
        "SL-07",
        "SL-09",
        "SL-14",
        "Seen in an alert",
        "Some payments can't be seen: an alert that mentions AutoPay or a mandate is read as a notice, not a payment. You can add those payments by hand.",
        "Subscription {n} of {N}",
        "Subscriptions you keep",
        "This deletes every subscription and AutoPay record and the payments they keep. This can't be undone, and Riyo may suggest these shops again. Your \\\"Not a subscription\\\" and \\\"Not an AutoPay\\\" answers are kept. See Privacy for how long.",
        "This record is no longer on your list.",
        "To change the name or amount, go back and turn on Show amounts.",
        "Turned off",
        "Type a day such as 20 Nov, not after today.",
        "Use a shop name of up to 60 characters, not a phone number or a number on its own.",
        "W-01",
        "W-02",
        "W-03",
        "W-04",
        "W-05",
        "W-06",
        "W-07",
        "W-08",
        "W-09",
        "W-10",
        "W-12",
        "W-13",
        "W-14",
        "W-15",
        "W-16",
        "W-17",
        "W-18",
        "W-19",
        "W-20",
        "W-21",
        "W-22",
        "W-23",
        "W-24",
        "W-25",
        "W-26",
        "W-27",
        "W-33",
        "W-34",
        "W-35",
        "W-36",
        "W-38",
        "W-39",
        "W-40",
        "W-41",
        "W-42",
        "W-43",
        "W-44",
        "W-45",
        "W-46",
        "W-47",
        "W-48",
        "W-49",
        "W-51",
        "W-52",
        "W-53",
        "W-54",
        "W-55",
        "W-56",
        "W-57",
        "W-58",
        "W-59",
        "W-60",
        "W-61",
        "W-62",
        "W-63",
        "W-64",
        "W-65",
        "W-67",
        "W-68",
        "W-70",
        "W-71",
        "W-72",
        "W-73",
        "W-74",
        "W-75",
        "W-76",
        "W-77",
        "W-78",
        "W-79",
        "W-80",
        "W-81",
        "W-82",
        "W-83",
        "W-84",
        "W-85",
        "W-87",
        "W-88",
        "W-89",
        "W-90",
        "W-91",
        "W-92",
        "W-93",
        "W-94",
        "You have an active AutoPay for {name}.",
        "You haven't kept any AutoPays. Riyo may suggest one when it sees an AutoPay alert it still keeps, or you can add one yourself.",
        "You haven't kept any subscriptions. Riyo may suggest one when the alerts it still keeps show a pattern, or you can add one yourself.",
        "You marked this cancelled. You told Riyo its AutoPay is active.",
        "You said {interval}",
        "You've reached {n} kept records. Remove one to add another.",
        "Your {name} payment changed from {X} to {Y}.",
        "addPaymentByHand",
        "added",
        "applyOwnerAnswer",
        "autopay",
        "cancel",
        "cant-match",
        "collapsed",
        "confirmInterval",
        "detail-actions",
        "detail-facts",
        "detail-history",
        "detail-lines",
        "duplicate",
        "expanded",
        "extra",
        "fields",
        "fits",
        "fortnight",
        "insert",
        "interval",
        "keep",
        "lines",
        "list",
        "looks",
        "m-\${r.recordId}",
        "markQuestionShown",
        "mio/",
        "mio/add/",
        "mio/add/{list}",
        "mio/autopay",
        "mio/record/",
        "mio/record/{id}/edit",
        "mio/record/{id}/payment",
        "mio/record/{id}?from={list}",
        "mio/subscriptions",
        "n",
        "not",
        "off",
        "often",
        "quarter",
        "remove",
        "removeAll",
        "removeRecord",
        "said",
        "save",
        "setAutopayStatus",
        "shown",
        "slot",
        "still",
        "subscription",
        "subscriptions",
        "tiles",
        "two-\$i",
        "unsure",
        "usual",
        "yes",
        "{day}",
        "{day}: This payment fits more than one of your subscriptions.",
        "{name} as its hidden form, and •••• for an amount, in an approved string that has no hidden form of its own",
        "{name} payment hasn't appeared yet.",
        "{name}: Not enough history kept to tell.",
        "₹{X}",
    )
    private val mb2Removed: Set<String> = setOf(
        "\$n AutoPays you keep",
        "\$n subscriptions you keep",
        "\${RecurringStrings.SECTION_CANCELLED} (\${cancelled.size})",
        "All \$stored stored notifications are permanently deleted from this phone. Rules and learning are kept.",
        "Edit name or amount",
        "Keep \$name in your Subscriptions?",
        "Last AutoPay alert seen \${RecurringStrings.day(it)}",
        "Looks \${intervalWord(r.interval)}, worked out from \$observed payments you've kept",
        "Possible AutoPay \${i + 1} of \${sug.autopay.size}",
        "Possible AutoPays \$n",
        "Possible subscription \${i + 1} of \${sug.subscriptions.size}",
        "Possible subscriptions \$n",
        "Remove \$n records",
        "Riyo can only suggest what it has seen in alerts it still keeps. To match payments with your list, Riyo matches shop names after ignoring letter case and trimming or collapsing whitespace. Punctuation and company suffixes must match. Riyo has no list of well-known shop names and does not check who a shop is, so it may miss a payment or show the same shop twice when an alert writes its name differently.",
        "Riyo saw \$n payments to \$name about a \$interval apart. Keep it in your Subscriptions?",
        "Riyo will not suggest those again until you reset learning.",
        "Subscription \$ordinal of \$total",
        "You haven't kept any subscriptions. Riyo will suggest some when it sees a pattern, or you can add one.",
        "You said \${intervalWord(r.interval)}",
        "You've reached \$n kept records. Remove one to add another.",
        "\\b(cancel(?:l)?ed|revoked|stopped|deactivated|disabled|removed|terminated|paused)\\b",
        "h-\$i",
    )

    /**
     * Restated in the WAL-KEEP build (0.64.2/130; WAL-KEEP phase 0 plan R7, under the owner's Continuous Development Directive as
     * Master chose (CHOICE_LOG, the WAL-KEEP rows); the Look 1 'later builds restate' item N10): every src/main literal WAL-KEEP
     * adds (4) and replaces (1), written out. Generated against the MB-2 tip 1a242fc1 with a port of Look1Source.literals() that
     * reproduces Look1Recorded's count and hash at 180a4dcd. The additions are the kept-file infix, two log lines (names only,
     * never shown) and the data inventory's database row, which is Master's Q-4 interim (a) ("WAL-KEEP plan R3 written" row):
     * PROPOSED wording, owner approval pending. The replacement is that row's old text.
     */
    private val walKeepAdded: Set<String> = setOf(
        ".kept-",
        "Files left by an interrupted conversion can't be matched to their database safely; every file is kept",
        "Set aside \${f.name} as \${kept.name}; nothing is deleted",
        "databases/riyo.db (+ -wal, -shm, -journal, .convert, .previous, .source, and set-aside .kept- files: empty files, files too short to be a database, and SQLite -shm index files)",
    )
    private val walKeepRemoved: Set<String> = setOf(
        "databases/riyo.db (+ -wal, -shm, -journal, .convert, .previous, .source)",
    )


    /**
     * Restated in the Look 2 build (Look 2 plan R5 P-40 and L2-T14; the owner's Look 2 approval line, sha256 8d37eb6d80e8f776...: "No word
     * changes except the bar labels' case"): the literal set is the base's (WAL-KEEP's tip 92cdfc88; regenerated at the 131 rebase, unchanged), plus exactly the six visible capitals
     * (Home exists), plus only these non-shown names, written out (93): the 23 Lucide paths and names with the preview's circle()
     * builder text, test tags, probe names and semantics key names. Nothing is removed (the spoken Dio ... Tio stay literals).
     */
    /**
     * Contract v2.3 #54 (launch picks, DRAFT wording): Proof, not promises (SentProof, Privacy Center) and the first-day
     * reveal on Home (FirstDayReveal). Their own literal changes, written out (20); nothing is removed.
     */
    private val v23Added: Set<String> = setOf(
        "\$needed of them needed you.",
        "\$saw, but it may not have seen the whole day. \$need",
        "\$saw. \$need",
        "\${bytes(sentBytes)} sent",
        "%,d bytes",
        "0 bytes sent",
        "1 byte",
        "1 of them needed you.",
        "Android on this phone doesn't share how much Riyo has sent. Riyo still has no internet permission, so Android blocks every connection it could make.",
        "Got it",
        "HomeViewModel.firstDay",
        "None of them needed you right away.",
        """Riyo saw ${"$"}seen notification${"$"}{if (seen == 1) "" else "s"} today""",
        "See it in Android settings",
        "Since your phone last started, Android has counted \${bytes(sentBytes)} sent by Riyo. Riyo has no internet permission, so this should be 0.",
        "Since your phone last started, Android has counted nothing sent by Riyo. Android keeps this count, not Riyo.",
        "Your first day with Riyo",
        "Your phone can't report this",
        "first-day",
        "reveal:first-day"
    )

    private val look2Visible: Set<String> = setOf("DIO", "FIO", "LIO", "MIO", "RIO", "TIO")
    private val look2NotShown: Set<String> = setOf(
        "M\${cx - r} \${cy}a\$r \$r 0 1 0 \${2 * r} 0a\$r \$r 0 1 0 \${-2 * r} 0",
        "M10 11v6",
        "M10 9H8",
        "M10.268 21a2 2 0 0 0 3.464 0",
        "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z",
        "M12 16v-4",
        "M12 19l-7-7l7-7",
        "M12 20v2",
        "M12 2v2",
        "M12 5l7 7l-7 7",
        "M12 5v14",
        "M12 8h.01",
        "M12 8v4",
        "M14 11v6",
        "M14 2v4a2 2 0 0 0 2 2h4",
        "M15 12l-8.373 8.373a1 1 0 1 1-3-3L12 9",
        "M15 18l-6-6l6-6",
        "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
        "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",
        "M15 5l4 4",
        "M16 13H8",
        "M16 17H8",
        "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2",
        "M16 3.13a4 4 0 0 1 0 7.75",
        "M17 3h2a2 2 0 0 1 2 2v2",
        "M17.66 17.66l1.41 1.41",
        "M18 15l4-4",
        "M18 6L6 18",
        "M19 12H5",
        "M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6",
        "M19 7V4a1 1 0 0 0-1-1H5a2 2 0 0 0 0 4h15a1 1 0 0 1 1 1v4h-3a2 2 0 0 0 0 4h3a1 1 0 0 0 1-1v-2a1 1 0 0 0-1-1",
        "M19.07 4.93l-1.41 1.41",
        "M2 12h2",
        "M20 12h2",
        "M20 6L9 17l-5-5",
        "M21 15l-3.086-3.086a2 2 0 0 0-2.828 0L6 21",
        "M21 17v2a2 2 0 0 1-2 2h-2",
        "M21 21l-4.3-4.3",
        "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
        "M21.5 11.5l-1.914-1.914A2 2 0 0 1 19 8.172V7l-2.26-2.26a6 6 0 0 0-4.202-1.756L9 2.96l.92.82A6.18 6.18 0 0 1 12 8.4V10l2 2h1.172a2 2 0 0 1 1.414.586L18.5 14.5",
        "M22 21v-2a4 4 0 0 0-3-3.87",
        "M22 8c0-2.3-.8-4.3-2-6",
        "M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
        "M3 12h.01",
        "M3 18h.01",
        "M3 5v14a2 2 0 0 0 2 2h15a1 1 0 0 0 1-1v-4",
        "M3 6h.01",
        "M3 6h18",
        "M3 7V5a2 2 0 0 1 2-2h2",
        "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326",
        "M4 2C2.8 3.7 2 5.7 2 8",
        "M4.93 4.93l1.41 1.41",
        "M5 12h14",
        "M5 16v-2a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v2",
        "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        "M6 6l12 12",
        "M6.34 17.66l-1.41 1.41",
        "M7 21H5a2 2 0 0 1-2-2v-2",
        "M8 12h13",
        "M8 18h13",
        "M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2",
        "M8 6h13",
        "M9 18l6-6l-6-6",
        "RiyoBarColors",
        "RiyoBarLabel",
        "RiyoDomain",
        "arrow-left",
        "arrow-right",
        "bell-ring",
        "chevron-left",
        "chevron-right",
        "domain-button",
        "file-text",
        "hammer",
        "icon-button",
        "image",
        "info",
        "lio-icon-button",
        "lio-outline-pill",
        "nav-disc",
        "nav-icon-\$i",
        "nav-label-\$i",
        "nav-pill-\$i",
        "nav-row",
        "nav-underline-\$i",
        "network",
        "riyo-glyph",
        "sun",
        "switchThumb",
        "switchTrack",
        "top-back",
        "trash-2",
        "users",
    )

    @Test fun noOtherWordingChange_theLiteralSetIs180a4dcds_withOnlyTheseChanges() {
        val now = Look1Source.literals()
        val probeNames = setOf("RiyoProbeSite", "RiyoLook", "RiyoGround", "RiyoContentColor")
        val expectedChange = (now - oldLine + newLine).let { it }
        assertTrue("the new line is a literal", newLine in now)
        assertTrue("the old line is gone", oldLine !in now)
        probeNames.forEach { assertTrue("$it is a probe key name", it in now) }
        // Restated in the circles build: circles' own literal changes are exactly the written-out sets above; the rest is 180a4dcd's.
        circlesAdded.forEach { assertTrue("circles adds '$it'", it in now) }
        circlesRemoved.forEach { assertTrue("circles replaces '$it'", it !in now) }
        // Restated in the MB-2 build (Master's pin P-22 of the MB-2 plan): MB-2's own literal changes are exactly the written-out sets above.
        mb2Added.forEach { assertTrue("MB-2 adds '$it'", it in now) }
        mb2Removed.forEach { assertTrue("MB-2 replaces '$it'", it !in now) }
        // Restated in the WAL-KEEP build: WAL-KEEP's own literal changes are exactly the written-out sets above.
        walKeepAdded.forEach { assertTrue("WAL-KEEP adds '$it'", it in now) }
        walKeepRemoved.forEach { assertTrue("WAL-KEEP replaces '$it'", it !in now) }
        // Look 2 (P-40): its own literal changes are exactly the two written-out sets above.
        (look2Visible + look2NotShown).forEach { assertTrue("Look 2 adds '$it'", it in now) }
        // Contract v2.3 #54: its own literal changes are exactly the written-out set above.
        v23Added.forEach { assertTrue("v2.3 adds '$it'", it in now) }
        val asAtBase = (now - newLine - probeNames - circlesAdded - mb2Added - walKeepAdded - look2Visible - look2NotShown - v23Added + oldLine + circlesRemoved + mb2Removed + walKeepRemoved).toSortedSet()
        assertEquals(Look1Recorded.LITERALS_COUNT, asAtBase.size)
        assertEquals(Look1Recorded.LITERALS_SHA256, Look1Source.sha256(asAtBase.joinToString("\n")))
        assertTrue(expectedChange.isNotEmpty())
    }
}

/** N10, UI part: under "Theme", the approved words; the chips System, Light and Dark unchanged. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1WordsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun settingsShowsTheApprovedThemeLine_andTheSameThreeChips() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        runBlocking { app.container.settings.setOnboardingDone(true) }
        compose.setContent {
            val controller = rememberNavController()
            val vm: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = RiyoViewModels.Factory)
            RiyoTheme(dark = false) { SettingsScreen(Nav(controller), vm) }
        }
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Theme")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Light, dark, or follow your phone")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodes(hasText("Warm light, deep-teal dark, or follow your phone")).fetchSemanticsNodes().isEmpty())
        listOf("System", "Light", "Dark").forEach { l -> assertTrue(l, compose.onAllNodes(hasText(l), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) }
    }
}
