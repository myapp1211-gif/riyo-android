package com.riyo.app.data.local

import android.annotation.SuppressLint
import android.os.Build
import androidx.annotation.RequiresApi

/** S2: no key exists under [alias]. Thrown on a read: Riyo never makes a key there (only [SecretCipher.ensureKey] does). */
class KeyAliasMissing(val alias: String) : java.security.GeneralSecurityException("No Keystore key under the alias")

/** Why a Keystore-sealed value didn't open. Only DEFINITE may ever be treated as loss. */
enum class KeyFailure { DEFINITE, UNAVAILABLE }

/**
 * S1/S3 (salt and key fix, SALT_AND_KEY_CHECK_2026-11-25 section 4): the one place that reads Android's Keystore errors.
 * Conservative: DEFINITE only on evidence that can't be transient. UnrecoverableKeyException is NOT such evidence: Android
 * throws it for any error while loading a key except "not found" (keystore2/AndroidKeyStoreProvider.java:445-448), a
 * restarting daemon included (KeyStore2.java:104-127). Below API 33 the cause can't be read with public API, so anything
 * but a bad tag, an invalidated key at use or (API 31+) a missing alias is UNAVAILABLE.
 *
 * [sdk] is Build.VERSION.SDK_INT unless a test passes one; the API-specific reads stay in the @RequiresApi helpers below and
 * are reached only behind an `sdk >=` check on that parameter, which lint can't follow (hence the NewApi suppressions).
 */
object KeyFailures {
    @SuppressLint("NewApi")              // guarded by the sdk parameter (Build.VERSION.SDK_INT), see the KDoc above
    fun classify(t: Throwable, sdk: Int = Build.VERSION.SDK_INT): KeyFailure = when {
        t is javax.crypto.AEADBadTagException -> KeyFailure.DEFINITE              // the bytes don't authenticate under the loaded key
        t is android.security.keystore.KeyPermanentlyInvalidatedException -> KeyFailure.DEFINITE   // at use, after withKey's one reload
        t is KeyAliasMissing -> if (sdk >= 31) KeyFailure.DEFINITE else KeyFailure.UNAVAILABLE      // keystore1 can say "absent" on a binder error
        sdk >= 33 && saysKeyIsGone(t) -> KeyFailure.DEFINITE
        else -> KeyFailure.UNAVAILABLE
    }

    /** The pause before the one in-line retry, or null for none: definite, or Android asks for seconds (the next read, start or Try again retries). */
    @SuppressLint("NewApi")              // guarded by the sdk parameter (Build.VERSION.SDK_INT), see the KDoc above
    fun retryDelayMs(t: Throwable, sdk: Int = Build.VERSION.SDK_INT, jitter: () -> Long = { (Math.random() * 100).toLong() }): Long? {
        if (t is javax.crypto.AEADBadTagException || (t is KeyAliasMissing && sdk >= 31)) return null
        if (sdk >= 33 && saysKeyIsGone(t)) return null
        if (sdk >= 31) busyHint(t)?.let { return it.coerceIn(20L, 200L) }          // BackendBusyException: Android's own hint
        if (sdk >= 33 && asksForSeconds(t)) return null                             // exponential (first wait 5-30 s), connectivity, reboot
        return 50L + jitter()                                                        // binder, daemon, provider: one short pause
    }

    private fun causes(t: Throwable) = generateSequence(t) { it.cause }.take(8)

    @RequiresApi(33) private fun keyStore(t: Throwable) = causes(t).filterIsInstance<android.security.KeyStoreException>().firstOrNull()

    @RequiresApi(33) private fun saysKeyIsGone(t: Throwable): Boolean {
        val k = keyStore(t) ?: return false
        return !k.isTransientFailure && !k.isSystemError && !k.requiresUserAuthentication() &&
            (k.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_CORRUPTED ||
                k.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_DOES_NOT_EXIST)
    }

    @RequiresApi(33) private fun asksForSeconds(t: Throwable): Boolean {
        val k = keyStore(t) ?: return false
        return k.isTransientFailure && k.retryPolicy != android.security.KeyStoreException.RETRY_NEVER &&
            k.numericErrorCode != android.security.KeyStoreException.ERROR_KEY_OPERATION_EXPIRED   // that one: re-create and retry now
    }

    @RequiresApi(31) private fun busyHint(t: Throwable): Long? =
        causes(t).filterIsInstance<android.security.keystore.BackendBusyException>().firstOrNull()?.backOffHintMillis
}
