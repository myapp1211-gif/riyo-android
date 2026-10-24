package com.riyo.app.domain.mio

import com.riyo.app.domain.mio.MioTestKit.candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MIO M-A (owner lock 2026-10-23, items 1, 5, 8, 9 and the hard limits): the gate is deterministic and pure; Mio is a pure
 * package that touches no storage, no network, no log and is not read by Fio; M-A changed no database version, permission or
 * listener.
 */
class MioBoundaryTest {
    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile
    private val moduleRoot: File = root.parentFile.parentFile.parentFile
    private val mioSources get() = File(root, "com/riyo/app/domain/mio").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    // ---------------------------------------------------------------- the gate

    @Test fun validationNamesEveryWayAnObservationCannotBecomeAnEvent() {
        assertEquals(null, MioEvidenceGate.validate(candidate("ok", merchant = "X")))
        assertEquals(InsufficientReason.NO_AMOUNT, MioEvidenceGate.validate(candidate("a", amount = null)))
        assertEquals(InsufficientReason.INVALID_AMOUNT, MioEvidenceGate.validate(candidate("b", amount = 0.0)))
        assertEquals(InsufficientReason.INVALID_AMOUNT, MioEvidenceGate.validate(candidate("b2", amount = -5.0)))
        assertEquals(InsufficientReason.INVALID_AMOUNT, MioEvidenceGate.validate(candidate("b3", amount = Double.NaN)))
        assertEquals(InsufficientReason.NO_DIRECTION, MioEvidenceGate.validate(candidate("c", dir = null)))
        assertEquals(InsufficientReason.NON_INR_CURRENCY, MioEvidenceGate.validate(candidate("d", currency = CurrencyReading.Unsupported("EUR", 40.0))))
        assertEquals(InsufficientReason.NO_CURRENCY, MioEvidenceGate.validate(candidate("e", currency = CurrencyReading.NotStated)))
        assertEquals(InsufficientReason.NOT_MONEY_EVIDENCE, MioEvidenceGate.validate(candidate("f", source = MoneySourceClass.CONVERSATIONAL)))
    }

    @Test fun anInsufficientObservationIsNeverCountedOrMerged() {
        val r = MioEvidenceGate.resolve(listOf(candidate("a", amount = null), candidate("b", amount = 2500.0, merchant = "Amazon", pkg = "x.two")))
        assertEquals(1, r.events.size)
        assertEquals(1, r.notCounted)
        assertEquals("b", r.events.single().id)
    }

    @Test fun resolutionIsDeterministicAndIndependentOfArrivalOrder() {
        val items = listOf(
            candidate("1", pkg = "x.one", at = 0, merchant = "Amazon", last4 = "1234"),
            candidate("2", pkg = "x.two", at = 60_000, merchant = "Amazon", last4 = "1234"),
            candidate("3", pkg = "x.three", at = 120_000, merchant = "Amazon", last4 = "1234", stage = EvidenceStage.CONFIRMATION),
            candidate("4", pkg = "x.one", at = 180_000, merchant = "Flipkart", last4 = "1234"),
        )
        val a = MioEvidenceGate.resolve(items)
        val b = MioEvidenceGate.resolve(items.reversed())
        assertEquals(a.events, b.events)
        assertEquals(listOf(3, 1), a.events.map { it.observations.size })
    }

    @Test fun twoEventsThatBothFitLeaveTheObservationUncertainRatherThanPickingOne() {
        // Two earlier reports that do not say they are one (one names only the account, the other only the merchant); a third
        // report fits both equally well: the evidence cannot choose, so it merges into neither.
        val e1 = candidate("1", pkg = "x.one", at = 0, merchant = null, last4 = "1234")
        val e2 = candidate("2", pkg = "x.two", at = 1000, merchant = "Amazon", last4 = null)
        val c = candidate("3", pkg = "x.three", at = 2000, merchant = "Amazon", last4 = "1234")
        val r = MioEvidenceGate.resolve(listOf(e1, e2, c))
        assertEquals(3, r.events.size)
        assertTrue(r.events.all { it.mayIncludeDuplicate })
        assertFalse(r.events.any { it.observations.size > 1 })
    }

    // ---------------------------------------------------------------- boundaries

    @Test fun mioIsPureNoAndroidNoNetworkNoLogNoStorage() {
        val bannedImports = listOf("import android", "import java.net", "import java.io", "import okhttp", "import retrofit", "import androidx", "import com.riyo.app.data")
        val bannedCalls = listOf("Log.", "Timber", "println(", "System.out", "SharedPreferences")
        val hits = mioSources.flatMap { f ->
            f.readLines().filter { l -> bannedImports.any { l.trim().startsWith(it) } || (!l.trimStart().startsWith("*") && !l.trimStart().startsWith("//") && bannedCalls.any { l.contains(it) }) }
                .map { "${f.name}: ${it.trim()}" }
        }
        assertTrue("impure Mio code: $hits", hits.isEmpty())
    }

    @Test fun fioNeverReadsMio() {
        val behaviour = File(root, "com/riyo/app/domain/behaviour")
        val hits = behaviour.walkTopDown().filter { it.isFile && it.extension == "kt" && it.readText().contains("domain.mio") }.map { it.name }.toList()
        assertTrue("Fio code reads Mio: $hits", hits.isEmpty())
    }

    @Test fun noMoneyTextIsEverLoggedFromTheMoneyPath() {
        val paths = listOf("domain/engine/ContextualAmount.kt", "domain/engine/FinancialParser.kt", "domain/mio")
        val hits = paths.flatMap { p ->
            val f = File(root, "com/riyo/app/$p")
            (if (f.isDirectory) f.walkTopDown().filter { it.isFile }.toList() else listOf(f)).flatMap { file ->
                file.readLines().filter { it.contains("Log.") || it.contains("println(") }.map { "${file.name}: ${it.trim()}" }
            }
        }
        assertTrue("logging in the money path: $hits", hits.isEmpty())
    }

    @Test fun mAChangedNoPermissionNoListenerNoDatabaseVersion() {
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertFalse(Regex("""<uses-permission[^>]*INTERNET""").containsMatchIn(manifest))
        assertFalse(Regex("""<uses-permission[^>]*(READ_SMS|RECEIVE_SMS)""").containsMatchIn(manifest))
        assertEquals("one notification listener only", 1, Regex("""android\.permission\.BIND_NOTIFICATION_LISTENER_SERVICE""").findAll(manifest).count())
        val db = File(root, "com/riyo/app/data/local/RiyoDatabase.kt").readText()
        assertTrue("Room stays at v29", Regex("""version\s*=\s*29\b""").containsMatchIn(db))
        val schemas = File(moduleRoot, "schemas").walkTopDown().filter { it.isFile && it.name == "30.json" }.toList()
        assertTrue("no v30 schema in M-A: $schemas", schemas.isEmpty())
    }
}
