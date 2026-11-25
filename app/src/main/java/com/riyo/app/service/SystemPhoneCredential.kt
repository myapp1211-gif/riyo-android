package com.riyo.app.service

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.activity.result.contract.ActivityResultContracts
import com.riyo.app.domain.lock.AuthResult
import com.riyo.app.domain.lock.LockPurpose
import com.riyo.app.ui.lock.AppLockWords

/**
 * Core Amendment D clause (3): the phone's own credential through the phone's built-in prompt (`android.hardware.biometrics`,
 * no library; owner's build line of 25 Nov 2026: "using the phone's built-in prompt; NO NEW LIBRARY"). Fingerprint or face
 * where the phone offers it, otherwise or as a fallback the phone's PIN, pattern or password. Riyo stores no secret and binds
 * no key (clause (6)): the prompt is asked for no CryptoObject.
 *
 * API levels (checked against the SDK's api-versions.xml for android-35, 25 Nov 2026):
 *  - 30+: `BiometricPrompt` with `setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)` (since 30). WEAK includes
 *    STRONG (`BIOMETRIC_STRONG | BIOMETRIC_WEAK == BIOMETRIC_WEAK`), so face unlock of either class is offered; with no key
 *    binding a stronger class buys nothing here.
 *  - 29: `BiometricPrompt` with `setDeviceCredentialAllowed(true)` (since 29) when `BiometricManager.canAuthenticate()`
 *    (since 29) says a biometric is ready; otherwise the phone's credential screen directly.
 *  - 28: `BiometricPrompt` (since 28) with a "PIN, pattern or password" button that opens the phone's credential screen;
 *    if the biometric is missing, not enrolled, locked out or unavailable, the credential screen opens instead.
 *  - 26-27: no system biometric prompt exists; the phone's credential screen only
 *    (`KeyguardManager.createConfirmDeviceCredentialIntent`, since 21).
 * `BiometricPrompt.authenticate` and `BiometricManager.canAuthenticate` need `android.permission.USE_BIOMETRIC` (since 28),
 * the one permission the owner authorised for this build.
 *
 * Construct it in `onCreate`, after `super.onCreate` (it registers for the credential screen's result before the activity
 * starts, and reads the screen's saved state).
 *
 * M-1 (security review, 25 Nov 2026): every answer names the controller's ask ([AppLockController.onAskResult]); this object
 * keeps no purpose of its own. The ask the credential screen was opened for is kept in the screen's saved state, so a rebuilt
 * screen (rotation, dark mode, font or split-screen change) answers that same ask; a screen that has gone for good without an
 * answer (the task swiped away) no longer blocks the next ask ([screenGone]). Riyo stays locked in every case until the phone
 * itself says yes.
 */
class SystemPhoneCredential(private val activity: ComponentActivity, private val lock: AppLockController) : PhoneCredential {
    private var credentialAsk: String? = null
    private var credentialFallback = false
    private val confirm = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val ask = credentialAsk ?: return@registerForActivityResult       // nothing this screen opened: ignored, still locked
        credentialAsk = null
        lock.onAskResult(ask, if (r.resultCode == Activity.RESULT_OK) AuthResult.Success(credentialFallback) else AuthResult.Cancelled)
    }

    init {
        // If the saved state cannot be read or kept, the answer after a rebuild is ignored (still locked) and Unlock asks again.
        runCatching {
            activity.savedStateRegistry.consumeRestoredStateForKey(SAVED_KEY)?.let { saved ->
                credentialFallback = saved.getBoolean(SAVED_FALLBACK)
                credentialAsk = saved.getString(SAVED_ASK)?.also { lock.adopt(it, this) }
            }
            activity.savedStateRegistry.registerSavedStateProvider(SAVED_KEY) {
                android.os.Bundle().apply { credentialAsk?.let { putString(SAVED_ASK, it); putBoolean(SAVED_FALLBACK, credentialFallback) } }
            }
        }
    }

    private val keyguard: KeyguardManager? get() = activity.getSystemService(KeyguardManager::class.java)

    override fun isDeviceSecure(): Boolean = keyguard?.isDeviceSecure == true

    override fun screenGone(): Boolean = activity.isFinishing || activity.isDestroyed

    @Suppress("DEPRECATION")
    override fun biometricsUsable(): Boolean? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
            activity.getSystemService(BiometricManager::class.java)?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
            activity.getSystemService(BiometricManager::class.java)?.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT == Build.VERSION_CODES.P -> null        // Android 9 has no way to ask before showing the prompt
        else -> false                                                  // Android 8: no system biometric prompt
    }

    override fun authenticate(purpose: LockPurpose) {
        val ask = lock.askInFlight(purpose) ?: return                 // nothing in flight for this purpose: nothing to answer
        if (!isDeviceSecure()) { lock.onAskResult(ask, AuthResult.NoCredential); return }
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> prompt(ask, purpose, fallbackOnBiometricError = false, configure = ::allowBiometricOrCredential)
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
                if (biometricsUsable() == true) prompt(ask, purpose, fallbackOnBiometricError = false, configure = ::allowCredentialQ) else credentialScreen(ask, purpose, fallback = true)
            Build.VERSION.SDK_INT == Build.VERSION_CODES.P -> prompt(ask, purpose, fallbackOnBiometricError = true) { credentialButtonP(it, ask, purpose) }
            else -> credentialScreen(ask, purpose, fallback = true)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun allowBiometricOrCredential(b: BiometricPrompt.Builder): BiometricPrompt.Builder =
        b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun allowCredentialQ(b: BiometricPrompt.Builder): BiometricPrompt.Builder = b.setDeviceCredentialAllowed(true)

    @RequiresApi(Build.VERSION_CODES.P)
    private fun credentialButtonP(b: BiometricPrompt.Builder, ask: String, purpose: LockPurpose): BiometricPrompt.Builder =
        b.setNegativeButton(AppLockWords.PROMPT_USE_CREDENTIAL, activity.mainExecutor) { _, _ -> credentialScreen(ask, purpose, fallback = false) }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun prompt(ask: String, purpose: LockPurpose, fallbackOnBiometricError: Boolean, configure: (BiometricPrompt.Builder) -> BiometricPrompt.Builder) {
        val (title, subtitle) = AppLockWords.prompt(purpose)
        val builder = configure(BiometricPrompt.Builder(activity).setTitle(title).setSubtitle(subtitle))
        var handedOver = false
        builder.build().authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                if (!handedOver) lock.onAskResult(ask, AuthResult.Success())
            }
            // A single failed try: the phone's own prompt carries on and handles the limits (clause (7)); Riyo counts nothing.
            override fun onAuthenticationFailed() = Unit
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                if (handedOver) return
                if (fallbackOnBiometricError && errorCode in BIOMETRIC_MISSING) {
                    handedOver = true
                    credentialScreen(ask, purpose, fallback = true)
                    return
                }
                lock.onAskResult(ask, when (errorCode) {
                    BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> AuthResult.Cancelled
                    ERROR_NO_DEVICE_CREDENTIAL -> AuthResult.NoCredential
                    ERROR_NEGATIVE_BUTTON -> { handedOver = true; return }      // Android 9: the credential button took over
                    else -> AuthResult.Unavailable
                })
            }
        })
    }

    @Suppress("DEPRECATION")
    private fun credentialScreen(ask: String, purpose: LockPurpose, fallback: Boolean) {
        val (title, subtitle) = AppLockWords.prompt(purpose)
        val intent: Intent = keyguard?.createConfirmDeviceCredentialIntent(title, subtitle)
            ?: run { lock.onAskResult(ask, AuthResult.NoCredential); return }
        credentialAsk = ask
        credentialFallback = fallback
        runCatching { confirm.launch(intent) }.onFailure { credentialAsk = null; lock.onAskResult(ask, AuthResult.Unavailable) }
    }

    private companion object {
        /** The screen's saved state (M-1): the ask the credential screen is open for, and whether it was the fallback. */
        const val SAVED_KEY = "com.riyo.app.applock.credential"
        const val SAVED_ASK = "ask"
        const val SAVED_FALLBACK = "fallback"
        /** `BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL` (14, since 29) and `BIOMETRIC_ERROR_NEGATIVE_BUTTON` (13), by value for API 28. */
        const val ERROR_NO_DEVICE_CREDENTIAL = 14
        const val ERROR_NEGATIVE_BUTTON = 13
        /** No biometric on this phone, none enrolled, locked out, or unavailable: Android 9 asks for the credential instead. */
        val BIOMETRIC_MISSING = setOf(
            BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT, BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS, BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT,
            BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT,
        )
    }
}
