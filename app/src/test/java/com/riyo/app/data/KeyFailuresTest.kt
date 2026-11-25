package com.riyo.app.data

import android.security.keystore.BackendBusyException
import android.security.keystore.KeyPermanentlyInvalidatedException
import com.riyo.app.data.local.KeyAliasMissing
import com.riyo.app.data.local.KeyFailure
import com.riyo.app.data.local.KeyFailures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.InvalidKeyException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException

/**
 * Codes from android/system/keystore2/ResponseCode.java and keymint/ErrorCode.java (SALT_AND_KEY_CHECK_2026-11-25 section 4.3).
 * The framework's KeyStoreException(int, String) constructor is hidden, so tests reach it by reflection (never app code).
 */
internal object KeystoreCodes {
    const val SYSTEM_ERROR = 4
    const val LOCKED = 2
    const val VALUE_CORRUPTED = 8
    const val INVALID_OPERATION_HANDLE = -28
    const val SECURE_HW_BUSY = -48

    fun keystoreError(code: Int): android.security.KeyStoreException =
        android.security.KeyStoreException::class.java.getConstructor(Int::class.javaPrimitiveType, String::class.java).newInstance(code, "test")

    /** The shape Android gives for any key-load error but "not found" (keystore2/AndroidKeyStoreProvider.java:445-448). */
    fun atLoad(code: Int): UnrecoverableKeyException =
        UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(keystoreError(code)) }

    /** The shape Android gives for a KeyMint error at Cipher.init (keystore2/KeyStoreCryptoOperationUtils.java:110-129). */
    fun atInit(code: Int): InvalidKeyException = InvalidKeyException("Keystore operation failed", keystoreError(code))
}

/** S1/S3: the one place that reads Android's Keystore errors. DEFINITE only on evidence that can't be transient. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeyFailuresTest {
    private val noJitter = { 0L }

    @Test fun k1_loadError_systemError_isUnavailable_onEveryApi() {
        val e = KeystoreCodes.atLoad(KeystoreCodes.SYSTEM_ERROR)
        listOf(26, 31, 33, 36).forEach { sdk -> assertEquals("sdk $sdk", KeyFailure.UNAVAILABLE, KeyFailures.classify(e, sdk)) }
        listOf(26, 31, 33, 36).forEach { sdk -> assertNotNull("sdk $sdk: one short retry", KeyFailures.retryDelayMs(e, sdk)) }
    }

    @Test fun k2_loadError_keyCorrupted_isDefinite_from33_only() {
        val e = KeystoreCodes.atLoad(KeystoreCodes.VALUE_CORRUPTED)
        assertEquals(KeyFailure.DEFINITE, KeyFailures.classify(e, 33))
        assertEquals(KeyFailure.DEFINITE, KeyFailures.classify(e, 36))
        assertEquals("the cause can't be read below 33", KeyFailure.UNAVAILABLE, KeyFailures.classify(e, 32))
        assertNull("definite: no in-line retry", KeyFailures.retryDelayMs(e, 33))
    }

    @Test fun k3_loadError_withoutCause_isUnavailable() {
        val e = UnrecoverableKeyException("Failed to obtain information about key")
        listOf(26, 31, 33, 36).forEach { sdk -> assertEquals("sdk $sdk", KeyFailure.UNAVAILABLE, KeyFailures.classify(e, sdk)) }
    }

    @Test fun k4_badTag_isDefinite_andNeverRetried() {
        val e = AEADBadTagException("tag")
        listOf(26, 31, 33, 36).forEach { sdk ->
            assertEquals(KeyFailure.DEFINITE, KeyFailures.classify(e, sdk))
            assertNull(KeyFailures.retryDelayMs(e, sdk))
        }
    }

    @Test fun k5_aliasMissing_isDefiniteFrom31_unavailableAndRetriedBefore() {
        val e = KeyAliasMissing("riyo_prefs_key")
        assertEquals(KeyFailure.DEFINITE, KeyFailures.classify(e, 31))
        assertEquals(KeyFailure.DEFINITE, KeyFailures.classify(e, 36))
        assertNull(KeyFailures.retryDelayMs(e, 31))
        assertEquals("keystore1 can say absent on a binder error", KeyFailure.UNAVAILABLE, KeyFailures.classify(e, 30))
        assertEquals(50L, KeyFailures.retryDelayMs(e, 30, noJitter))
    }

    @Test fun k6_busy_usesAndroidsHint_capped() {
        listOf(31, 34).forEach { sdk ->
            assertEquals(70L, KeyFailures.retryDelayMs(BackendBusyException(70), sdk))
            assertEquals("capped", 200L, KeyFailures.retryDelayMs(BackendBusyException(5_000), sdk))
            assertEquals("also when wrapped", 70L, KeyFailures.retryDelayMs(java.security.ProviderException("x", BackendBusyException(70)), sdk))
            assertEquals(KeyFailure.UNAVAILABLE, KeyFailures.classify(BackendBusyException(70), sdk))
        }
    }

    @Test fun k7_keymintBusy_asksForSeconds_noInlineRetry() {
        val e = KeystoreCodes.atInit(KeystoreCodes.SECURE_HW_BUSY)
        assertNull(KeyFailures.retryDelayMs(e, 33)); assertNull(KeyFailures.retryDelayMs(e, 36))
        val below = KeyFailures.retryDelayMs(e, 30)!!
        assertTrue("50-150 ms below 33: $below", below in 50L..150L)
        assertEquals("busy is not loss", KeyFailure.UNAVAILABLE, KeyFailures.classify(e, 36))
    }

    @Test fun k8_operationExpired_isRetriedSoon() {
        val e = KeystoreCodes.atInit(KeystoreCodes.INVALID_OPERATION_HANDLE)
        val ms = KeyFailures.retryDelayMs(e, 34)!!
        assertTrue("a short delay: $ms", ms in 50L..150L)
        assertEquals(KeyFailure.UNAVAILABLE, KeyFailures.classify(e, 34))
    }

    @Test fun k9_locked_isUnavailable() {
        listOf(KeystoreCodes.atLoad(KeystoreCodes.LOCKED), KeystoreCodes.atInit(KeystoreCodes.LOCKED)).forEach { e ->
            listOf(26, 33, 36).forEach { sdk -> assertEquals("sdk $sdk", KeyFailure.UNAVAILABLE, KeyFailures.classify(e, sdk)) }
        }
    }

    @Test fun k10_kpie_isDefinite_butStillGetsTheOneReload() {
        val e = KeyPermanentlyInvalidatedException()
        listOf(26, 33, 36).forEach { sdk ->
            assertEquals(KeyFailure.DEFINITE, KeyFailures.classify(e, sdk))
            assertNotNull("withKey's one reload still happens", KeyFailures.retryDelayMs(e, sdk))
        }
    }
}
