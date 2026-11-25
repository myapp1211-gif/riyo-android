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
 * Construct it in `onCreate` (it registers for the credential screen's result before the activity starts).
 */
class SystemPhoneCredential(private val activity: ComponentActivity, private val lock: AppLockController) : PhoneCredential {
    private var credentialPurpose: LockPurpose? = null
    private var credentialFallback = false
    private val confirm = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val purpose = credentialPurpose ?: LockPurpose.UNLOCK
        credentialPurpose = null
        lock.onAuthResult(purpose, if (r.resultCode == Activity.RESULT_OK) AuthResult.Success(credentialFallback) else AuthResult.Cancelled)
    }

    private val keyguard: KeyguardManager? get() = activity.getSystemService(KeyguardManager::class.java)

    override fun isDeviceSecure(): Boolean = keyguard?.isDeviceSecure == true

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
        if (!isDeviceSecure()) { lock.onAuthResult(purpose, AuthResult.NoCredential); return }
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> prompt(purpose, fallbackOnBiometricError = false, configure = ::allowBiometricOrCredential)
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
                if (biometricsUsable() == true) prompt(purpose, fallbackOnBiometricError = false, configure = ::allowCredentialQ) else credentialScreen(purpose, fallback = true)
            Build.VERSION.SDK_INT == Build.VERSION_CODES.P -> prompt(purpose, fallbackOnBiometricError = true) { credentialButtonP(it, purpose) }
            else -> credentialScreen(purpose, fallback = true)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun allowBiometricOrCredential(b: BiometricPrompt.Builder): BiometricPrompt.Builder =
        b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun allowCredentialQ(b: BiometricPrompt.Builder): BiometricPrompt.Builder = b.setDeviceCredentialAllowed(true)

    @RequiresApi(Build.VERSION_CODES.P)
    private fun credentialButtonP(b: BiometricPrompt.Builder, purpose: LockPurpose): BiometricPrompt.Builder =
        b.setNegativeButton(AppLockWords.PROMPT_USE_CREDENTIAL, activity.mainExecutor) { _, _ -> credentialScreen(purpose, fallback = false) }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun prompt(purpose: LockPurpose, fallbackOnBiometricError: Boolean, configure: (BiometricPrompt.Builder) -> BiometricPrompt.Builder) {
        val (title, subtitle) = AppLockWords.prompt(purpose)
        val builder = configure(BiometricPrompt.Builder(activity).setTitle(title).setSubtitle(subtitle))
        var handedOver = false
        builder.build().authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                if (!handedOver) lock.onAuthResult(purpose, AuthResult.Success())
            }
            // A single failed try: the phone's own prompt carries on and handles the limits (clause (7)); Riyo counts nothing.
            override fun onAuthenticationFailed() = Unit
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                if (handedOver) return
                if (fallbackOnBiometricError && errorCode in BIOMETRIC_MISSING) {
                    handedOver = true
                    credentialScreen(purpose, fallback = true)
                    return
                }
                lock.onAuthResult(purpose, when (errorCode) {
                    BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> AuthResult.Cancelled
                    ERROR_NO_DEVICE_CREDENTIAL -> AuthResult.NoCredential
                    ERROR_NEGATIVE_BUTTON -> { handedOver = true; return }      // Android 9: the credential button took over
                    else -> AuthResult.Unavailable
                })
            }
        })
    }

    @Suppress("DEPRECATION")
    private fun credentialScreen(purpose: LockPurpose, fallback: Boolean) {
        val (title, subtitle) = AppLockWords.prompt(purpose)
        val intent: Intent = keyguard?.createConfirmDeviceCredentialIntent(title, subtitle)
            ?: run { lock.onAuthResult(purpose, AuthResult.NoCredential); return }
        credentialPurpose = purpose
        credentialFallback = fallback
        runCatching { confirm.launch(intent) }.onFailure { credentialPurpose = null; lock.onAuthResult(purpose, AuthResult.Unavailable) }
    }

    private companion object {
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
