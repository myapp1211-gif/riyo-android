package com.riyo.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Seals and opens small values. The real one keeps its key in the Android Keystore (never leaves the phone). */
interface SecretCipher {
    fun seal(plain: ByteArray): ByteArray
    fun open(sealed: ByteArray): ByteArray
}

/** AES-256-GCM with a non-exportable Android Keystore key. */
class KeystoreCipher(private val alias: String) : SecretCipher {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    override fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }
    override fun open(sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        return c.doFinal(sealed.copyOfRange(12, sealed.size))
    }
}

/** AES-GCM with a key held in memory: for tests (Robolectric has no Android Keystore). */
class MemoryCipher(raw: ByteArray = ByteArray(32) { 7 }) : SecretCipher {
    private val key = SecretKeySpec(raw, "AES")
    override fun seal(plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }
    override fun open(sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        return c.doFinal(sealed.copyOfRange(12, sealed.size))
    }
}

/**
 * Contract v4, Decision 7: settings values holding content, identifiers or derived intelligence (S / I / D) are stored
 * encrypted. A value that can't be sealed is not written in plaintext; a value that can't be opened reads as absent.
 */
object SecretBox {
    @Volatile var cipher: SecretCipher = KeystoreCipher("riyo_prefs_key")
    private const val PREFIX = "e1:"

    fun seal(value: String): String? = runCatching {
        PREFIX + java.util.Base64.getEncoder().encodeToString(cipher.seal(value.toByteArray(Charsets.UTF_8)))
    }.getOrNull()

    fun open(stored: String?): String? {
        if (stored == null || !stored.startsWith(PREFIX)) return null
        return runCatching { String(cipher.open(java.util.Base64.getDecoder().decode(stored.removePrefix(PREFIX))), Charsets.UTF_8) }.getOrNull()
    }
}

/**
 * Contract v4, Decision 5: identifiers derived from a sender (a name, a number, a chat) are kept outside the encrypted
 * content store only as a device-local salted hash ("h:" + 16 bytes of HMAC-SHA256). The salt never leaves the phone.
 */
object IdHash {
    @Volatile private var salt: ByteArray = ByteArray(32) { (it * 31 + 11).toByte() }      // replaced at app start

    fun install(salt: ByteArray) { this.salt = salt.copyOf() }

    fun of(raw: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt, "HmacSHA256")) }
        return "h:" + mac.doFinal(raw.toByteArray(Charsets.UTF_8)).copyOf(16).joinToString("") { "%02x".format(it) }
    }

    fun isHashed(value: String) = value.startsWith("h:")

    private sealed class Salt { class Ok(val bytes: ByteArray) : Salt(); object Unavailable : Salt(); object Lost : Salt() }

    /** Reads the sealed salt through the Keystore. Damaged or unsealable for good = Lost; anything transient = Unavailable. */
    private fun read(f: File): Salt {
        val stored = try { f.readText() } catch (t: Throwable) { return Salt.Unavailable }
        val sealed = runCatching { java.util.Base64.getDecoder().decode(stored.removePrefix("e1:")) }.getOrNull()
        if (!stored.startsWith("e1:") || sealed == null || sealed.size < 29) return Salt.Lost
        val plain = try {
            String(SecretBox.cipher.open(sealed), Charsets.UTF_8)
        } catch (e: javax.crypto.AEADBadTagException) { return Salt.Lost }
        catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) { return Salt.Lost }
        catch (e: java.security.UnrecoverableKeyException) { return Salt.Lost }
        catch (t: Throwable) { return Salt.Unavailable }
        val bytes = runCatching { java.util.Base64.getDecoder().decode(plain) }.getOrNull()
        return if (bytes != null && bytes.size == 32) Salt.Ok(bytes) else Salt.Lost
    }

    /**
     * The salt for this phone: random, kept sealed by [SecretBox] in app-private storage, written durably and read back.
     * Null = unavailable right now (never overwritten). A salt that can never be opened again is replaced, which orphans
     * the stored hashes (no content is lost); that replacement is recorded ([SALT_RESET]), never silent.
     */
    fun loadOrCreate(context: Context): ByteArray? {
        val f = File(context.filesDir, SALT_FILE)
        DurableFiles.discardLeftover(f)
        if (f.exists()) when (val s = read(f)) {
            is Salt.Ok -> return s.bytes
            is Salt.Unavailable -> return null
            is Salt.Lost -> context.getSharedPreferences(DatabaseStorage.PREFS, Context.MODE_PRIVATE).edit().putLong(SALT_RESET, System.currentTimeMillis()).commit()
        }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val sealed = SecretBox.seal(java.util.Base64.getEncoder().encodeToString(fresh)) ?: return null
        runCatching { DurableFiles.write(f, sealed.toByteArray(Charsets.UTF_8)) }.getOrElse { return null }
        return (read(f) as? Salt.Ok)?.bytes?.takeIf { it.contentEquals(fresh) }
    }

    /** When the salt had to be replaced (hashes orphaned), or 0. */
    const val SALT_RESET = "salt_reset_at"

    const val SALT_FILE = "riyo_id_salt"
}
