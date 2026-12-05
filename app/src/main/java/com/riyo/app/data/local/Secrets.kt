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
    /** S2: makes sure a key exists, creating one ONLY if none does (never replaces one). True = created now. Memory ciphers: false. */
    fun ensureKey(): Boolean = false
}

/**
 * AES-256-GCM with a non-exportable Android Keystore key.
 *
 * The key handle is cached after the first load: reloading AndroidKeyStore, getKey and a fresh Cipher.init on every call
 * saturated the keystore daemon (ANR storm, 24 Oct). The handle is a reference to a key that never leaves the secure hardware,
 * and no key material is ever read or logged. The cache is dropped (and the call retried once against a fresh load, after the
 * pause Android asks for) the moment the key is reported invalid, lost or unusable, so every storage-error state behaves exactly
 * as before: a failure still throws to the caller, nothing is ever returned or stored in plaintext. A tampered/foreign ciphertext
 * (AEADBadTagException) is not a key problem and leaves the cache alone.
 *
 * S2 (salt and key fix): a read never makes a key. A missing key throws [KeyAliasMissing]; only [ensureKey], called where Riyo
 * writes a new secret (first run, or after a definite loss), makes one, and never over an existing one.
 */
class KeystoreCipher internal constructor(
    private val alias: String,
    private val createKey: () -> SecretKey = { createNew(alias) },
    private val pause: (Long) -> Unit = { Thread.sleep(it) },
    /** The key under [alias], or null if there is none. Never creates one. */
    private val loadKey: () -> SecretKey?,
) : SecretCipher {
    constructor(alias: String) : this(alias, loadKey = { loadExisting(alias) })

    @Volatile private var cached: SecretKey? = null
    @Volatile private var gen = 0L
    private val loadLock = Any()

    override val generation: Long get() = gen

    private fun key(): SecretKey {
        cached?.let { return it }
        synchronized(loadLock) {
            cached?.let { return it }
            // S2: a missing key is reported, never silently re-made under the same alias.
            return (loadKey() ?: throw KeyAliasMissing(alias)).also { cached = it }
        }
    }

    override fun ensureKey(): Boolean {
        synchronized(loadLock) {
            if (cached != null) return false
            loadKey()?.let { cached = it; return false }
            cached = createKey(); gen++
            return true
        }
    }

    private fun drop(stale: SecretKey?) {
        synchronized(loadLock) { if (cached === stale) { cached = null; gen++ } }
    }

    /**
     * Runs [op] with the cached key. On a key/provider failure (never a bad tag) the key is dropped and, after the pause Android
     * asks for, tried once more with a fresh load (S3). No retry for a definite failure or when Android asks for seconds.
     */
    private fun <T> withKey(op: (SecretKey) -> T): T {
        val k = try { key() } catch (e: Exception) { retryAfterPause(e); return op(key()) }     // S3: a failed load is retried once too
        try { return op(k) }
        catch (e: javax.crypto.AEADBadTagException) { throw e }
        catch (e: java.security.GeneralSecurityException) { drop(k); retryAfterPause(e); return op(key()) }
        catch (e: java.security.ProviderException) { drop(k); retryAfterPause(e); return op(key()) }
        catch (e: IllegalStateException) { drop(k); retryAfterPause(e); return op(key()) }
    }

    /** S3: rethrows [e] when no retry is due; otherwise waits Android's hint (at most 200 ms, once per call). */
    private fun retryAfterPause(e: Exception) { val ms = KeyFailures.retryDelayMs(e) ?: throw e; if (ms > 0) pause(ms) }

    override fun seal(plain: ByteArray): ByteArray = withKey { k ->
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k)
        c.iv + c.doFinal(plain)
    }
    override fun open(sealed: ByteArray): ByteArray = withKey { k ->
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        c.doFinal(sealed.copyOfRange(12, sealed.size))
    }

    private companion object {
        fun loadExisting(alias: String): SecretKey? =
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(alias, null) as? SecretKey

        fun createNew(alias: String): SecretKey =
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            }.generateKey()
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

    fun open(stored: String?): String? = (openResult(stored) as? SecretBox.Opened.Ok)?.value

    /**
     * As [open], with the reason. Only an Ok is remembered (unchanged rule: an unreadable value is retried, never frozen).
     * Y2-a (Y1_Y5_CHECK_2026-11-25): the lock guards the map only, never a Keystore call, so a reader (the screen's thread among
     * them) never waits behind another thread's slow open. Two threads may open the same new value once each; both get the same text.
     */
    fun openResult(stored: String?): SecretBox.Opened {
        if (stored == null) return SecretBox.Opened.Absent
        val c = SecretBox.cipher
        val g = c.generation
        synchronized(this) {
            if (c !== cipherRef || g != gen) { map.clear(); cipherRef = c; gen = g }
            map[stored]?.let { return SecretBox.Opened.Ok(it) }
        }
        val r = SecretBox.openResult(stored)                                            // outside the lock
        if (r is SecretBox.Opened.Ok) synchronized(this) {
            if (cipherRef === c && gen == g && c.generation == g) {                     // unchanged rule: only if the key handle held
                map[stored] = r.value
                while (map.size > max) { val it = map.keys.iterator(); it.next(); it.remove() }
            }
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
    /** The phone's own salt; null until [install], and for the whole process when storage couldn't be opened. */
    @Volatile private var salt: ByteArray? = null
    /**
     * X1: never a built-in constant. A constant is in every copy of the app and the same on every phone, so a hash made with it
     * can be reversed for a name or number by trying candidates, and matched across phones. Until [install]: a random salt for
     * this process only, never written down, so nothing hashed with it is guessable or linkable, or can match anything later.
     */
    private val processOnly: ByteArray by lazy { ByteArray(32).also { SecureRandom().nextBytes(it) } }

    fun install(salt: ByteArray) { this.salt = salt.copyOf() }

    /** X1: true once the phone's own salt is installed. A hash that will be STORED is made only then. */
    val installed: Boolean get() = salt != null

    fun of(raw: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt ?: processOnly, "HmacSHA256")) }
        return "h:" + mac.doFinal(raw.toByteArray(Charsets.UTF_8)).copyOf(16).joinToString("") { "%02x".format(it) }
    }

    /** Contract v2.3 #50: the installed salt, for the password-encrypted full backup only (null when none is installed). */
    fun saltForBackup(): ByteArray? = salt?.copyOf()

    /** Contract v2.3 #50: [salt] sealed by THIS phone's settings key, in the salt file's own form, for a restore. Null = can't seal. */
    fun sealedForRestore(salt: ByteArray): String? = if (salt.size != 32) null else SecretBox.seal(java.util.Base64.getEncoder().encodeToString(salt))

    /** Tests only: back to "no salt installed". */
    internal fun uninstallForTests() { salt = null }

    fun isHashed(value: String) = value.startsWith("h:")

    private sealed class Salt { class Ok(val bytes: ByteArray) : Salt(); object Unavailable : Salt(); object Lost : Salt() }

    /** Reads the sealed salt through the Keystore. Damaged, or a DEFINITE key failure ([KeyFailures]) = Lost; anything else = Unavailable. */
    private fun read(f: File): Salt {
        val stored = try { f.readText() } catch (t: Throwable) { return Salt.Unavailable }
        val sealed = runCatching { java.util.Base64.getDecoder().decode(stored.removePrefix("e1:")) }.getOrNull()
        if (!stored.startsWith("e1:") || sealed == null || sealed.size < 29) return Salt.Lost
        val plain = try {
            String(SecretBox.cipher.open(sealed), Charsets.UTF_8)
        } catch (t: Throwable) {
            // S1: UnrecoverableKeyException is also Android's type for a busy or restarting Keystore at key load: not loss.
            return if (KeyFailures.classify(t) == KeyFailure.DEFINITE) Salt.Lost else Salt.Unavailable
        }
        val bytes = runCatching { java.util.Base64.getDecoder().decode(plain) }.getOrNull()
        return if (bytes != null && bytes.size == 32) Salt.Ok(bytes) else Salt.Lost
    }

    /**
     * The salt for this phone: random, kept sealed by [SecretBox] in app-private storage, written durably and read back.
     * Null = unavailable right now (never overwritten). A salt that can never be opened again (damaged, or a DEFINITE key
     * failure) is replaced, which orphans the stored hashes (no content is lost); that replacement is recorded ([SALT_RESET],
     * with a count) once the new salt is on disk, never silent. A Keystore key made here is recorded too.
     */
    fun loadOrCreate(context: Context): ByteArray? {
        val f = File(context.filesDir, SALT_FILE)
        DurableFiles.discardLeftover(f)
        val replacing = f.exists() && when (val s = read(f)) {
            is Salt.Ok -> return s.bytes
            is Salt.Unavailable -> { android.util.Log.w("RiyoStorage", "The ID salt can't be opened right now (not lost); nothing replaced"); return null }
            is Salt.Lost -> true
        }
        // S2: the only place the settings key is ever made: first run, or a definite loss with the key gone too.
        val keyMade = runCatching { SecretBox.cipher.ensureKey() }.getOrElse { return null }
        if (keyMade) DatabaseStorage.note(context, PREFS_KEY_MADE)            // a key made is recorded even if the steps below fail
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val sealed = SecretBox.seal(java.util.Base64.getEncoder().encodeToString(fresh)) ?: return null
        runCatching { DurableFiles.write(f, sealed.toByteArray(Charsets.UTF_8)) }.getOrElse { return null }
        // Recorded once it is on disk (before: written even when the replacement then failed). Name, time and count only.
        if (replacing) DatabaseStorage.note(context, SALT_RESET_EVENT)                // keeps the existing key salt_reset_at
        return (read(f) as? Salt.Ok)?.bytes?.takeIf { it.contentEquals(fresh) }
    }

    /** When the salt had to be replaced (hashes orphaned), or 0. */
    const val SALT_RESET = "salt_reset_at"
    /** S2: the event behind [SALT_RESET] (`salt_reset_at`, `salt_reset_count`) and the settings key's creation (`prefs_key_made_at/_count`). */
    private const val SALT_RESET_EVENT = "salt_reset"
    private const val PREFS_KEY_MADE = "prefs_key_made"

    const val SALT_FILE = "riyo_id_salt"
}
