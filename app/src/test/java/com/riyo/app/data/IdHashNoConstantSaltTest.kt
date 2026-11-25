package com.riyo.app.data

import com.riyo.app.data.local.IdHash
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * X1 (KEY_SIDE_FINDINGS_X1_X4_2026-11-25 section 2): IdHash never hashes with a salt built into the app. Until the phone's own
 * salt is installed it uses a random salt for this process only, never written down. Plain JUnit.
 */
class IdHashNoConstantSaltTest {
    /** The constant the app used before X1 (Secrets.kt at ba24277e:150), only to prove it is no longer used. */
    private val oldConstant = ByteArray(32) { (it * 31 + 11).toByte() }
    private fun hmac(salt: ByteArray, raw: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt, "HmacSHA256")) }
        return "h:" + mac.doFinal(raw.toByteArray(Charsets.UTF_8)).copyOf(16).joinToString("") { "%02x".format(it) }
    }

    @Before fun noSalt() = IdHash.uninstallForTests()           // another test class may have installed one in this JVM
    @After fun tidy() = IdHash.uninstallForTests()

    @Test fun x1_1_beforeInstall_neverTheBuiltInConstant() {
        listOf("s:com.whatsapp:+91 73311 32223", "daily:com.game", "x").forEach { x ->
            assertNotEquals(x, hmac(oldConstant, x), IdHash.of(x))
        }
    }

    @Test fun x1_2_beforeInstall_stableWithinTheProcess_notInstalled() {
        assertFalse(IdHash.installed)
        assertEquals(IdHash.of("x"), IdHash.of("x"))
        assertTrue(IdHash.isHashed(IdHash.of("x")))
        assertFalse("nothing was installed by hashing", IdHash.installed)
    }

    @Test fun x1_3_afterInstall_usesThePhonesSalt() {
        val s = ByteArray(32) { (it + 1).toByte() }
        IdHash.install(s)
        assertTrue(IdHash.installed)
        assertEquals(hmac(s, "x"), IdHash.of("x"))
        assertEquals(hmac(s, "s:com.whatsapp:+91 73311 32223"), IdHash.of("s:com.whatsapp:+91 73311 32223"))
    }
}
