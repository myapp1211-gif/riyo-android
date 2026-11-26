package com.riyo.app.data

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.InMemoryPreferencesStore
import com.riyo.app.data.local.MemoryCipher
import com.riyo.app.data.local.SealedMemo
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SecretCipher
import com.riyo.app.data.prefs.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Y2-a and Y2-b (Y1_Y5_CHECK_2026-11-25 section 3; owner: "Y2 Yes without c", 26 Nov 2026). A reader never waits behind another
 * thread's slow Keystore call (the memo's lock guards its map only), and settings are decoded off the collector's thread, never
 * the screen's. Y2-c (saves on one settings thread) is not in this build. Written against APIs that existed before this build.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsThreadingTest {
    /** A cipher that can hold an open of one chosen ciphertext on a latch (a slow Keystore call), and records each open's thread. */
    private class GateCipher : SecretCipher {
        private val inner = MemoryCipher()
        @Volatile var holdPlain: String? = null
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        @Volatile var opens = 0
        @Volatile var gen = 0L
        val threads: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        override val generation: Long get() = gen
        override fun seal(plain: ByteArray): ByteArray = inner.seal(plain)
        override fun open(sealed: ByteArray): ByteArray {
            opens++; threads += Thread.currentThread().name
            val plain = inner.open(sealed)
            if (holdPlain != null && String(plain, Charsets.UTF_8) == holdPlain) { entered.countDown(); release.await(10, TimeUnit.SECONDS) }
            return plain
        }
    }

    private lateinit var saved: SecretCipher
    private lateinit var cipher: GateCipher
    @Before fun setUp() { saved = SecretBox.cipher; cipher = GateCipher(); SecretBox.cipher = cipher }
    @After fun tearDown() { cipher.release.countDown(); SecretBox.cipher = saved }

    @Test fun y2_1_aCachedRead_neverWaitsBehindAnotherThreadsKeystoreCall() {
        val memo = SealedMemo()
        val a = SecretBox.seal("value A")!!; val b = SecretBox.seal("value B")!!
        assertEquals("value B", memo.open(b))                                   // B is remembered
        cipher.holdPlain = "value A"
        val pool = Executors.newSingleThreadExecutor()
        try {
            val t1 = pool.submit<String?> { memo.open(a) }                       // T1 is inside a slow Keystore call for A
            assertTrue("sanity: T1 is inside the cipher", cipher.entered.await(5, TimeUnit.SECONDS))
            val reader = Executors.newSingleThreadExecutor()
            try {
                val cached = reader.submit<String?> { memo.open(b) }
                // Before Y2-a the memo's one lock was held during T1's Keystore call, so this read waited for it.
                assertEquals("a remembered value is read at once, without waiting for T1", "value B", cached.get(200, TimeUnit.MILLISECONDS))
            } finally { reader.shutdownNow() }
            cipher.release.countDown()
            assertEquals("value A", t1.get(5, TimeUnit.SECONDS))
            val opensAfter = cipher.opens
            assertEquals("value A", memo.open(a))
            assertEquals("A is remembered after T1's open", opensAfter, cipher.opens)
        } finally { cipher.release.countDown(); pool.shutdownNow() }
    }

    @Test fun y2_1b_aKeyDropDuringTheOpen_isNotRemembered() {
        val memo = SealedMemo()
        val a = SecretBox.seal("value A")!!
        cipher.holdPlain = "value A"
        val pool = Executors.newSingleThreadExecutor()
        try {
            val t1 = pool.submit<String?> { memo.open(a) }
            assertTrue(cipher.entered.await(5, TimeUnit.SECONDS))
            cipher.gen++                                                          // the key handle was dropped while T1 was inside
            cipher.release.countDown()
            assertEquals("value A", t1.get(5, TimeUnit.SECONDS))
        } finally { pool.shutdownNow() }
        cipher.holdPlain = null
        val before = cipher.opens
        assertEquals("value A", memo.open(a))
        assertEquals("not remembered across a key drop: opened again", before + 1, cipher.opens)
    }

    @Test fun y2_2_settingsAreDecodedOffTheCollectorsThread() {
        val store = InMemoryPreferencesStore()
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        runBlocking { SettingsRepository(context, store).setUserName("Sample Name") }
        cipher.threads.clear()
        var name: String? = null
        val t = Thread({ name = runBlocking { SettingsRepository(context, store).settings.first().userName } }, "riyo-test-main")
        t.start(); t.join(10_000)
        println("Y2-2 cipher opens during the read, by thread: ${cipher.threads}")
        assertEquals("Sample Name", name)
        assertTrue("sanity: the sealed name was opened", cipher.threads.isNotEmpty())
        assertFalse("no Keystore open on the collector's thread: ${cipher.threads}", cipher.threads.any { it.substringBefore(" @coroutine") == "riyo-test-main" })   // the coroutines debug agent appends " @coroutine#n"
    }
}
