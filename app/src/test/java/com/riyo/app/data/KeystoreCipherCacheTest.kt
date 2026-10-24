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

    @Test fun aKeyLostForGood_stillThrows_noPlaintextFallback_andIsRetriedNextCall() {
        val loads = AtomicInteger()
        val c = KeystoreCipher("a") { loads.incrementAndGet(); throw java.security.UnrecoverableKeyException("lost") }
        repeat(2) {
            try { c.seal(msg); fail("must not return anything") } catch (e: java.security.UnrecoverableKeyException) { }
        }
        assertEquals("nothing cached from a failed load: every call tries again", 2, loads.get())
    }

    @Test fun aKeyReplacedAfterInvalidation_cannotOpenOldData_andSaysSo() {
        val sealed = KeystoreCipher("a") { key(1) }.seal(msg)
        val loads = AtomicInteger()
        val c = KeystoreCipher("a") { if (loads.incrementAndGet() == 1) unusableKey() else key(2) }
        try { c.open(sealed); fail("old data must not open under a new key") } catch (e: AEADBadTagException) { }
    }
}
