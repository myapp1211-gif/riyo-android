package com.riyo.app.data

import com.riyo.app.data.local.KeystoreCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.AEADBadTagException
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Keystore ANR fix: the Keystore key handle is loaded once and reused; it is dropped the moment it is reported invalid or lost,
 * so a lost key still surfaces as the same failure (never a plaintext fallback). The loader stands in for AndroidKeyStore.
 */
class KeystoreCipherCacheTest {
    private fun key(b: Int) = SecretKeySpec(ByteArray(32) { b.toByte() }, "AES")
    private fun unusableKey(): SecretKey = object : SecretKey by key(1) { override fun getEncoded(): ByteArray? = null }   // Cipher.init rejects it
    private val msg = "hello".toByteArray()

    @Test fun keyIsLoadedOnce_acrossManySealsAndOpens() {
        val loads = AtomicInteger()
        val c = KeystoreCipher("a") { loads.incrementAndGet(); key(1) }
        val sealed = c.seal(msg)
        repeat(50) { assertArrayEquals(msg, c.open(sealed)); c.seal(msg) }
        assertEquals(1, loads.get())
    }

    @Test fun concurrentFirstUse_loadsOnce() {
        val loads = AtomicInteger()
        val c = KeystoreCipher("a") { loads.incrementAndGet(); Thread.sleep(30); key(1) }
        val pool = Executors.newFixedThreadPool(8)
        repeat(8) { pool.execute { c.seal(msg) } }
        pool.shutdown(); assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        assertEquals(1, loads.get())
    }

    @Test fun aBadTag_isNotAKeyProblem_cacheKept_andStillThrows() {
        val loads = AtomicInteger()
        val c = KeystoreCipher("a") { loads.incrementAndGet(); key(1) }
        val sealed = c.seal(msg); sealed[sealed.size - 1] = (sealed.last().toInt() xor 1).toByte()
        try { c.open(sealed); fail() } catch (e: AEADBadTagException) { }
        c.seal(msg)
        assertEquals(1, loads.get()); assertEquals(0L, c.generation)
    }

    @Test fun aKeyThatStopsWorking_isDropped_reloaded_andRetriedOnce() {
        val loads = AtomicInteger()
        val c = KeystoreCipher("a") { if (loads.incrementAndGet() == 1) unusableKey() else key(1) }
        val sealed = KeystoreCipher("a") { key(1) }.seal(msg)
        assertArrayEquals(msg, c.open(sealed))
        assertEquals("one reload after the failure", 2, loads.get()); assertEquals(1L, c.generation)
        c.open(sealed); assertEquals(2, loads.get())
    }

    // C5 (salt and key fix S3): renamed from aKeyLostForGood_stillThrows_noPlaintextFallback_andIsRetriedNextCall, which modelled
    // UnrecoverableKeyException as "lost for good"; Android also throws it for a busy or restarting Keystore at key load. A failed
    // load is now retried once after a pause, so the loads are 4 over two calls (was 2). Still: it throws, nothing is returned,
    // nothing is cached from a failed load and every call tries again.
    @Test fun aLoadFailure_isRetriedOnceAfterAPause_thenThrows_noPlaintext() {
        val loads = AtomicInteger()
        val pauses = mutableListOf<Long>()
        val c = KeystoreCipher("a", pause = { pauses += it }) { loads.incrementAndGet(); throw java.security.UnrecoverableKeyException("lost") }
        repeat(2) {
            try { c.seal(msg); fail("must not return anything") } catch (e: java.security.UnrecoverableKeyException) { }
        }
        assertEquals("nothing cached from a failed load: every call tries again, once more after a pause", 4, loads.get())
        assertEquals("one pause per call", 2, pauses.size)
    }

    // ------------------------------------------------------------ salt and key fix: S2 (never made on a read), S3 (retry after a pause)
    // Plain JUnit: Build.VERSION.SDK_INT reads 0 here, so the below-API-31 branch of KeyFailures runs.

    @Test fun c1_aMissingKey_isReported_neverCreatedOnARead() {
        val creates = AtomicInteger()
        val c = KeystoreCipher("a", createKey = { creates.incrementAndGet(); key(9) }, pause = { }) { null }
        try { c.seal(msg); fail("no key, nothing sealed") } catch (e: com.riyo.app.data.local.KeyAliasMissing) { assertEquals("a", e.alias) }
        try { c.open(ByteArray(40)); fail("no key, nothing opened") } catch (e: com.riyo.app.data.local.KeyAliasMissing) { }
        assertEquals("a read never makes a key", 0, creates.get())
    }

    @Test fun c2_ensureKey_createsOnlyWhenAbsent_neverReplaces() {
        val creates = AtomicInteger()
        val present = KeystoreCipher("a", createKey = { creates.incrementAndGet(); key(9) }) { key(1) }
        assertEquals(false, present.ensureKey()); assertEquals(0, creates.get()); assertEquals(0L, present.generation)
        var stored: SecretKey? = null
        val absent = KeystoreCipher("a", createKey = { creates.incrementAndGet(); key(2).also { stored = it } }) { stored }
        assertEquals(true, absent.ensureKey()); assertEquals(1, creates.get()); assertEquals(1L, absent.generation)
        assertEquals("a second call finds it", false, absent.ensureKey()); assertEquals(1, creates.get())
        assertArrayEquals("and it is the key used", msg, KeystoreCipher("a") { key(2) }.open(absent.seal(msg)))
    }

    @Test fun c3_aFailure_isRetriedOnce_afterAPause() {
        val loads = AtomicInteger()
        val pauses = mutableListOf<Long>()
        val c = KeystoreCipher("a", pause = { pauses += it }) { if (loads.incrementAndGet() == 1) unusableKey() else key(1) }
        val sealed = KeystoreCipher("a") { key(1) }.seal(msg)
        assertArrayEquals(msg, c.open(sealed))
        assertEquals("one reload after the failure", 2, loads.get())
        assertEquals("after one pause", 1, pauses.size)
        assertTrue("50-150 ms: ${pauses[0]}", pauses[0] in 50L..150L)
    }

    @Test fun c4_aBadTag_noPause_noRetry() {
        val loads = AtomicInteger()
        val pauses = mutableListOf<Long>()
        val c = KeystoreCipher("a", pause = { pauses += it }) { loads.incrementAndGet(); key(1) }
        val sealed = c.seal(msg); sealed[sealed.size - 1] = (sealed.last().toInt() xor 1).toByte()
        try { c.open(sealed); fail() } catch (e: AEADBadTagException) { }
        assertEquals(1, loads.get()); assertTrue("no pause", pauses.isEmpty())
    }

    @Test fun aKeyReplacedAfterInvalidation_cannotOpenOldData_andSaysSo() {
        val sealed = KeystoreCipher("a") { key(1) }.seal(msg)
        val loads = AtomicInteger()
        val c = KeystoreCipher("a") { if (loads.incrementAndGet() == 1) unusableKey() else key(2) }
        try { c.open(sealed); fail("old data must not open under a new key") } catch (e: AEADBadTagException) { }
    }
}
