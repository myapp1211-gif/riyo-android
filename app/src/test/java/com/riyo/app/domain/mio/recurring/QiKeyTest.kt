package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.PaymentMatching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Mio MB-1 (signed M5 R6 RK-1, RK-1A, RK-5 b; M5 section 9 tests 1, 2, 6 and 10; Master check M-4): the ONE A22 shop key is the
 * signed Q-I key. Letter case ignored, whitespace trimmed and collapsed (every `Char.isWhitespace()` character, the owner's
 * reading OQ-2 a), nothing else cleaned, floor 2, and only a payment handle (three or more digits anywhere before the first "@",
 * OQ-3 a) gives no key. Synthetic shop names only.
 */
class QiKeyTest {
    private val nbsp = ' '

    // ---------------------------------------------------------------- the key itself (M5 section 9 test 1)

    @Test fun letterCaseIsIgnoredAndWhitespaceIsTrimmedAndCollapsed() {
        assertEquals("streamflix", merchantKeyOf("STREAMFLIX"))
        assertEquals("streamflix", merchantKeyOf("StreamFlix"))
        assertEquals("acme stream", merchantKeyOf("  Acme   STREAM "))
        assertEquals("acme stream", merchantKeyOf("Acme\tStream"))
        assertEquals("acme stream", merchantKeyOf("Acme\n\r Stream"))
        assertEquals("OQ-2 a: a non-breaking space is whitespace", "acme stream", merchantKeyOf("${nbsp}Acme$nbsp${nbsp}Stream$nbsp"))
        assertEquals("OQ-2 a: an em space is whitespace", "acme stream", merchantKeyOf("Acme Stream"))
        assertEquals("a locale-free lowercase", "istanbul", merchantKeyOf("ISTANBUL"))
        // Negative control: without the collapse the two spellings would be two keys.
        assertNotEquals("acme   stream", merchantKeyOf("Acme   Stream"))
    }

    @Test fun punctuationAndCompanySuffixesAreSignificant() {
        assertEquals("streamflix pvt ltd", merchantKeyOf("Streamflix Pvt Ltd"))
        assertNotEquals(merchantKeyOf("Streamflix"), merchantKeyOf("Streamflix Pvt Ltd"))
        assertEquals("stream-flix", merchantKeyOf("Stream-Flix"))
        assertNotEquals(merchantKeyOf("Streamflix"), merchantKeyOf("Streamflix."))
        assertNotEquals(merchantKeyOf("Acme Stream"), merchantKeyOf("AcmeStream"))
        // Negative control: the OLD rule (Dio's) folds these into one, so a revert of merchantKeyOf to it fails this test.
        assertEquals(PaymentMatching.normaliseMerchant("Streamflix"), PaymentMatching.normaliseMerchant("Streamflix Pvt Ltd"))
    }

    @Test fun floorTwo() {
        assertNull(merchantKeyOf(null)); assertNull(merchantKeyOf("")); assertNull(merchantKeyOf("   ")); assertNull(merchantKeyOf("$nbsp$nbsp"))
        assertNull("one character is no key", merchantKeyOf("A")); assertNull(merchantKeyOf("  a  "))
        assertEquals("ab", merchantKeyOf("AB")); assertEquals("a.", merchantKeyOf("A."))
        assertEquals("a b", merchantKeyOf(" a  b "))
    }

    @Test fun onlyAPaymentHandleGivesNoKey_otherAtTextIsKept() {
        // RK-5 b: a payment handle (three or more digits before the first "@") gives no key.
        assertNull(merchantKeyOf("98765@upi")); assertNull(merchantKeyOf("q123456@ybl"))
        assertNull("OQ-3 a: three digits anywhere before the first @, not only together", merchantKeyOf("a1b2c3@ybl"))
        assertNull("the first @ counts", merchantKeyOf("x1y2z3@ok@bank"))
        // Other "@" text is kept in the key, whole.
        assertEquals("swiggy@icici", merchantKeyOf("Swiggy@ICICI"))
        assertEquals("two digits are not a handle", "ab12@ybl", merchantKeyOf("ab12@ybl"))
        assertEquals("digits after the @ do not count", "shop@1234", merchantKeyOf("shop@1234"))
        assertEquals("1234 shop", merchantKeyOf("1234 Shop"))
        // Negative control: the old rule cuts the "@" part, the Q-I key does not.
        assertEquals("swiggy", PaymentMatching.normaliseMerchant("swiggy@icici"))
    }

    @Test fun aRecordNameWithAnAtSignIsStillRefused() {
        val src = File(root, "data/repository/MioRecurringRepository.kt").readText()
        assertTrue("validName still refuses any '@' in a record name (RK-5 b)", src.contains("if (n.isEmpty() || n.length > 60 || '@' in n) return null"))
    }

    // ---------------------------------------------------------------- "Streamflix" kept, "Streamflix Pvt Ltd" (M5 section 9 test 6)

    @Test fun aKeptStreamflixTakesItsOwnSpellingButNotTheSuffixedOne() {
        val kept = RecurringTestKit.monthly23(merchant = "Streamflix")
        val day = RecurringTestKit.d(2026, 11, 23)
        assertTrue(PaymentToRecord.match(RecurringTestKit.fact("STREAMFLIX", day), listOf(kept), RecurringTestKit.CFG) is PaymentMatch.Attach)
        assertTrue(PaymentToRecord.match(RecurringTestKit.fact(" Streamflix  ", day), listOf(kept), RecurringTestKit.CFG) is PaymentMatch.Attach)
        assertEquals(PaymentMatch.None, PaymentToRecord.match(RecurringTestKit.fact("Streamflix Pvt Ltd", day), listOf(kept), RecurringTestKit.CFG))
        // And it may be suggested on its own: three "Streamflix Pvt Ltd" payments are not excluded by the kept "Streamflix" record.
        val events = RecurringTestKit.series("Streamflix Pvt Ltd", RecurringTestKit.d(2026, 8, 23), RecurringTestKit.d(2026, 9, 23), RecurringTestKit.d(2026, 10, 23))
        val s = RecurringSuggestions.compute(events, emptyList(), listOf(kept), { false }, RecurringTestKit.CFG, RecurringTestKit.zone)
        assertEquals(listOf("streamflix pvt ltd"), s.subscriptions.map { it.merchantKey })
        // Negative control: the same series under the kept record's own spelling is excluded.
        val same = RecurringTestKit.series("STREAMFLIX", RecurringTestKit.d(2026, 8, 23), RecurringTestKit.d(2026, 9, 23), RecurringTestKit.d(2026, 10, 23))
        assertTrue(RecurringSuggestions.compute(same, emptyList(), listOf(kept), { false }, RecurringTestKit.CFG, RecurringTestKit.zone).subscriptions.isEmpty())
    }

    // ---------------------------------------------------------------- Master check M-4: the old key from the Q-I key equals the old key from the name

    @Test fun theOldKeyOfTheQiKeyIsTheOldKeyOfTheName_overAFixedCorpus() {
        val corpus = listOf(
            "Streamflix", "STREAMFLIX", "  Streamflix  ", "Streamflix Pvt Ltd", "Streamflix${nbsp}Pvt${nbsp}Ltd", "Streamflix\tPVT\tLTD.",
            "Acme Stream Online Services Co", "Acme   Stream", "acme.stream", "Acme-Stream India", "Swiggy@ICICI", "swiggy @ icici",
            "q123456@ybl", "a1b2c3@ybl", "ab12@ybl", "shop@1234", "@", "@@", "a@", "Ltd", "Pvt Ltd", "A", "a.", " A ", "AB", "",
            "   ", "$nbsp", "İSTANBUL Pvt", "Café Ltd", "UPI Payments", "Prime Shop", "Big_Shop Ltd", "123 Stores", "x1y2z3@ok@bank",
        )
        corpus.forEach { x -> assertEquals("[$x]", PaymentMatching.normaliseMerchant(x), PaymentMatching.normaliseMerchant(merchantKeyOf(x))) }
    }

    @Test fun theOldKeyOfTheQiKeyIsTheOldKeyOfTheName_overGeneratedNames() {
        val parts = listOf("acme", "STREAM", "Shop", "pvt", "LTD", "India", "upi", "payments", "store", "services", "@", "1", "23", "456",
            " ", "  ", "$nbsp", "\t", "\n", ".", "-", "_", "x", "İ", "é", "@ybl", "online")
        val rnd = Random(20261127)
        repeat(5_000) {
            val x = (0 until rnd.nextInt(1, 7)).joinToString("") { parts[rnd.nextInt(parts.size)] }
            assertEquals("[$x]", PaymentMatching.normaliseMerchant(x), PaymentMatching.normaliseMerchant(merchantKeyOf(x)))
        }
    }

    // ---------------------------------------------------------------- one key in A22; Dio and Lio keep theirs (M5 section 9 test 2)

    private val root: File = File("src/main/java/com/riyo/app").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app").absoluteFile }
    private fun code(f: File) = f.readLines().filter { l -> val t = l.trimStart(); !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") }
    private fun rel(f: File) = f.relativeTo(root).path.replace('\\', '/')
    private val a22Files: List<File> get() = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.filter {
        val p = rel(it); p.startsWith("ui/mio/recurring/") || p.startsWith("domain/mio/recurring/") || p.startsWith("data/repository/MioRecurring") || p.startsWith("data/local/MioRecurring")
    }.toList()

    /** Lines of A22 code that use the old normalised rule. */
    private fun oldRuleUses(lines: List<Pair<String, String>>) = lines.filter { (_, l) -> l.contains("normaliseMerchant") || l.contains("PaymentMatching") }

    @Test fun everyA22FileReachesKeysOnlyThroughMerchantKeyOf_andTheOldRuleOnlyForTheOldCode() {
        val lines = a22Files.flatMap { f -> code(f).map { rel(f) to it.trim() } }
        val uses = oldRuleUses(lines)
        assertEquals("the old rule appears in A22 code only as the import and the RK-3 old-key function: $uses",
            listOf(
                "data/repository/MioRecurringRepository.kt" to "import com.riyo.app.domain.mio.PaymentMatching",
                "data/repository/MioRecurringRepository.kt" to "private fun oldKeyOf(qiKey: String): String? = PaymentMatching.normaliseMerchant(qiKey)",
            ),
            uses)
        val defs = lines.filter { (_, l) -> l.startsWith("fun merchantKeyOf(") }
        assertEquals("one key function", listOf("domain/mio/recurring/PaymentToRecord.kt"), defs.map { it.first })
        // oldKeyOf is used only to build the old-label code, never to store.
        val repo = code(File(root, "data/repository/MioRecurringRepository.kt")).joinToString("\n")
        assertEquals(2, Regex("""\boldKeyOf\(""").findAll(repo).count())
        assertTrue(repo.contains("oldKeyOf(key)?.let(::oldLabelHashOf)"))
        // Negative control: the scan sees an old-rule use when one is there.
        assertEquals(1, oldRuleUses(listOf("x.kt" to "val k = PaymentMatching.normaliseMerchant(name)")).size)
    }

    @Test fun diosOldRuleAndLiosKeyAreUnchanged() {
        assertEquals("acmestream", PaymentMatching.normaliseMerchant("Acme Stream Pvt Ltd"))
        assertEquals("swiggy", PaymentMatching.normaliseMerchant("Swiggy@ICICI"))
        assertNull(PaymentMatching.normaliseMerchant("q123456@ybl"))
        assertTrue(PaymentMatching.sameMerchant("amazon", "amazonpay"))
        val dio = File(root, "domain/mio/PaymentMatching.kt").readText()
        assertTrue(dio.contains("private val SUFFIX_WORDS = Regex(\"\"\"\\b(pvt|private|ltd|limited|llp|india|inc|payments?|upi|online|stores?|retail|services?)\\b\"\"\")"))
        assertTrue(dio.contains("val base = t.substringBefore('@').replace(SUFFIX_WORDS, \" \").filter { it.isLetterOrDigit() }"))
        assertEquals("Lio keeps its own key", "acme stream", com.riyo.app.domain.lio.Places.key("Acme Stream Pvt Ltd"))
    }
}
