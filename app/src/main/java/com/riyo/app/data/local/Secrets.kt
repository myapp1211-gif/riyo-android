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
    /** Changes whenever the cipher's key handle was dropped (key lost or invalidated), so anything memoised from it must be forgotten. */
    val generation: Long get() = 0L
}

/**
 * AES-256-GCM with a non-exportable Android Keystore key.
 *
 * The key handle is cached after the first load: reloading AndroidKeyStore, getKey and a fresh Cipher.init on every call
 * saturated the keystore daemon (ANR storm, 24 Oct). The handle is a reference to a key that never leaves the secure hardware,
 * and no key material is ever read or logged. The cache is dropped (and the call retried once against a fresh load) the moment
 * the key is reported invalid, lost or unusable, so every storage-error state behaves exactly as before: a failure still throws
 * to the caller, nothing is ever returned or stored in plaintext. A tampered/foreign ciphertext (AEADBadTagException) is not a
 * key problem and leaves the cache alone.
 */
class KeystoreCipher internal constructor(alias: String, private val loadKey: () -> SecretKey) : SecretCipher {
    constructor(alias: String) : this(alias, { loadOrCreateKey(alias) })

    @Volatile private var cached: SecretKey? = null
    @Volatile private var gen = 0L
    private val loadLock = Any()

    override val generation: Long get() = gen

    private fun key(): SecretKey {
        cached?.let { return it }
        synchronized(loadLock) {
            cached?.let { return it }
            return loadKey().also { cached = it }
        }
    }

    private fun drop(stale: SecretKey?) {
        synchronized(loadLock) { if (cached === stale) { cached = null; gen++ } }
    }

    /** Runs [op] with the cached key; on a key/provider failure (never a bad tag), drops the key and tries once more with a fresh load. */
    private fun <T> withKey(op: (SecretKey) -> T): T {
        val k = key()
        try { return op(k) }
        catch (e: javax.crypto.AEADBadTagException) { throw e }
        catch (e: java.security.GeneralSecurityException) { drop(k); return op(key()) }
        catch (e: java.security.ProviderException) { drop(k); return op(key()) }
        catch (e: IllegalStateException) { drop(k); return op(key()) }
    }

    override fun seal(plain: ByteArray): ByteArray = withKey { k ->
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k)
        c.iv + c.doFinal(plain)
    }
    override fun open(sealed: ByteArray): ByteArray = withKey { k ->
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        c.doFinal(sealed.copyOfRange(12, sealed.size))
    }

    private companion object {
        fun loadOrCreateKey(alias: String): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(alias, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            }.generateKey()
        }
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

    /** A1: why a stored value did or didn't open. Never logged with the stored or opened text. */
    sealed class Opened {
        class Ok(val value: String) : Opened()
        /** Nothing is stored. */
        object Absent : Opened()
        /** The Keystore failed this time (busy, daemon, provider; UnrecoverableKeyException is also the framework's transient type). Intact. */
        object Unavailable : Opened()
        /** Can never be opened with the current key (bad tag, invalidated, not a sealed value). Kept as stored (A1 Q2). */
        object Unreadable : Opened()
    }

    /** As [open], with the reason. The same throwables are caught as in [open]; only the classification is new. */
    fun openResult(stored: String?): Opened {
        if (stored == null) return Opened.Absent
        if (!stored.startsWith(PREFIX)) return Opened.Unreadable
        val bytes = runCatching { java.util.Base64.getDecoder().decode(stored.removePrefix(PREFIX)) }.getOrNull()
        if (bytes == null || bytes.size < 12 + 16) return Opened.Unreadable
        return try { Opened.Ok(String(cipher.open(bytes), Charsets.UTF_8)) }
        catch (e: javax.crypto.AEADBadTagException) { Opened.Unreadable }
        catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) { Opened.Unreadable }
        catch (t: Throwable) { Opened.Unavailable }
    }
}

/**
 * Decoded sealed values, keyed by the stored (encrypted) string, so an unchanged value costs no cipher call after the first read.
 * Only a successful decode is remembered (an unreadable value is retried, never frozen as absent). Forgotten wholesale when the
 * cipher is swapped or its key handle was dropped, and trimmed to the stored values still in use after every write. In memory only.
 */
internal class SealedMemo(private val max: Int = 32) {
    private val map = LinkedHashMap<String, String>()
    private var cipherRef: SecretCipher? = null
    private var gen = 0L

    @Synchronized fun open(stored: String?): String? = (openResult(stored) as? SecretBox.Opened.Ok)?.value

    /** As [open], with the reason. Only an Ok is remembered (unchanged rule: an unreadable value is retried, never frozen). */
    @Synchronized fun openResult(stored: String?): SecretBox.Opened {
        if (stored == null) return SecretBox.Opened.Absent
        val c = SecretBox.cipher
        if (c !== cipherRef || c.generation != gen) { map.clear(); cipherRef = c; gen = c.generation }
        map[stored]?.let { return SecretBox.Opened.Ok(it) }
        val r = SecretBox.openResult(stored)
        if (r is SecretBox.Opened.Ok && c.generation == gen) {
            map[stored] = r.value
            while (map.size > max) { val it = map.keys.iterator(); it.next(); it.remove() }
        }
        return r
    }

    /** Keeps only entries whose stored string is still [live]; a changed, removed or erased value is forgotten. */
    @Synchronized fun retain(live: Collection<String?>) { map.keys.retainAll(live.filterNotNull().toSet()) }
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
