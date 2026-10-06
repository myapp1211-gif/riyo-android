package com.riyo.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.ContactDates
import com.riyo.app.data.repository.PeopleRepository
import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.Relationship
import com.riyo.app.domain.profile.BirthdayCode
import com.riyo.app.service.BirthdayCards
import com.riyo.app.ui.BirthdayCardInbox
import com.riyo.app.ui.IncomingCard
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Gate C (Contract v1.9 §8): the Riyo birthday card. The code holds a name and a day and month only, nothing readable;
 * the card survives being shrunk and recompressed; nothing is stored until Remember.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class BirthdayCardTest {
    @get:Rule val tmp = TemporaryFolder()
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(400)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)

    @Test fun code_roundTrips_isUnreadable_andHasNoYear() {
        val a = BirthdayCode.encode("Asha", 19, 11, nonce = 7)
        val b = BirthdayCode.encode("Asha", 19, 11, nonce = 8)
        assertTrue(a.startsWith(BirthdayCode.PREFIX))
        assertNotEquals("each card looks different", a, b)
        assertEquals(BirthdayCode.Shared("Asha", 19, 11), BirthdayCode.decode(a))
        assertEquals(BirthdayCode.Shared("Asha", 19, 11), BirthdayCode.decode(b))
        assertEquals("19 November", BirthdayCode.decode(a)!!.dayText)
        // Nothing readable inside: not the name, not the numbers.
        val body = a.removePrefix(BirthdayCode.PREFIX)
        assertFalse(body.contains("Asha", ignoreCase = true))
        assertFalse(String(java.util.Base64.getUrlDecoder().decode(body), Charsets.ISO_8859_1).contains("Asha"))
        // Non-Latin names and a leap day.
        assertEquals(BirthdayCode.Shared("ആശ", 29, 2), BirthdayCode.decode(BirthdayCode.encode("ആശ", 29, 2)))
    }

    @Test fun anythingElse_isNotACard() {
        val good = BirthdayCode.encode("Asha", 19, 11, nonce = 1)
        listOf(null, "", "https://example.com", "RIYO1.", "RIYO1.!!!!", "RIYO2." + good.removePrefix(BirthdayCode.PREFIX)).forEach { assertNull(it, BirthdayCode.decode(it)) }
        // One changed character: rejected (checksum), never a wrong name or date.
        val i = good.length - 3
        val tampered = good.substring(0, i) + (if (good[i] == 'A') 'B' else 'A') + good.substring(i + 1)
        assertNull(BirthdayCode.decode(tampered))
        assertFalse(BirthdayCode.valid("Asha", 31, 2)); assertFalse(BirthdayCode.valid(" ", 1, 1)); assertFalse(BirthdayCode.valid("x".repeat(61), 1, 1))
    }

    @Test fun card_isReadAfterShrinkingAndJpeg_andNeverPrintsTheDate() {
        val code = BirthdayCode.encode("Asha Varma", 19, 11)
        val card = BirthdayCards.render("Asha Varma", code)
        assertEquals(BirthdayCards.WIDTH, card.width)
        assertEquals(BirthdayCode.Shared("Asha Varma", 19, 11), BirthdayCards.read(card))
        // As a messaging app might pass it on: half size, JPEG quality 60.
        val small = Bitmap.createScaledBitmap(card, card.width / 2, card.height / 2, true)
        val jpeg = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 60, it) }.toByteArray()
        val back = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(BirthdayCode.Shared("Asha Varma", 19, 11), BirthdayCards.read(back))
        // A screenshot-like copy with a border and the card off-centre.
        val shot = Bitmap.createBitmap(900, 1500, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).apply { drawColor(0xFF101820.toInt()); drawBitmap(small, 120f, 300f, null) } }
        assertEquals(BirthdayCode.Shared("Asha Varma", 19, 11), BirthdayCards.read(shot))
        // A photo with no card in it.
        assertNull(BirthdayCards.read(Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFF88AA99.toInt()) }))
        // For review only (build output, never committed).
        runCatching { File("build/birthday-card-sample.png").outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private class NoContacts : ContactDates {
        override fun permitted() = false
        override fun events(): List<ContactEvent> = emptyList()
        override fun phone(contactKey: String): String? = null
        override fun resolvePicked(uri: Uri): Pair<String, String>? = null
    }

    @Test fun remember_createsNameAndBirthdayOnly_andNeverTwice() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") })
        val repo = PeopleRepository(db, settings, NoContacts())
        assertEquals(PeopleRepository.CardResult.REMEMBERED, repo.rememberCard(BirthdayCode.Shared("Asha", 19, 11)))
        val p = repo.people().single()
        assertEquals("Asha", p.name); assertEquals(Relationship.OTHER, p.relationship)
        assertNull(p.contactKey); assertNull(p.senderLabel); assertNull(p.note)
        val m = repo.moments().single()
        assertEquals(MomentKind.BIRTHDAY, m.kind); assertEquals(19, m.day); assertEquals(11, m.month); assertNull("never a year", m.year)
        assertEquals(PeopleRepository.CardResult.ALREADY_KNOWN, repo.rememberCard(BirthdayCode.Shared("asha", 19, 11)))
        assertEquals(1, repo.moments().size)
        // Someone already known by name gets the birthday added to them, not a second person.
        val rahul = repo.addPerson(Person(name = "Rahul", relationship = Relationship.FRIEND))
        repo.addMoment(LifeMoment(personId = rahul, kind = MomentKind.ANNIVERSARY, month = 1, day = 2))
        assertEquals(PeopleRepository.CardResult.REMEMBERED, repo.rememberCard(BirthdayCode.Shared("Rahul", 3, 3)))
        assertEquals(2, repo.people().size)
        assertEquals(Relationship.FRIEND, repo.people().single { it.name == "Rahul" }.relationship)
        db.close()
    }

    @Test fun onlyImagesAreOffered() {
        IncomingCard.pending.value = null
        val uri = Uri.parse("content://media/external/images/1")
        IncomingCard.offer(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "hello"))
        assertNull(IncomingCard.pending.value)
        IncomingCard.offer(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri))
        assertEquals(uri, IncomingCard.pending.value)
        IncomingCard.pending.value = null
        IncomingCard.offer(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg"))
        assertEquals(uri, IncomingCard.pending.value)
        IncomingCard.pending.value = null
        // Never a file path (it could point inside Riyo's own storage).
        assertNull(BirthdayCards.read(ApplicationProvider.getApplicationContext(), Uri.parse("file:///data/data/com.riyo.app/databases/riyo.db")))
    }

    private fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    @Test fun inbox_asksFirst_thenRemembers() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        runBlocking { app.container.people.clearAll() }
        val png = ByteArrayOutputStream().also { BirthdayCards.render("Asha", BirthdayCode.encode("Asha", 19, 11)).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val uri = Uri.parse("content://com.example.gallery/card/1")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(png) }
        compose.setContent { RiyoTheme(dark = false) { BirthdayCardInbox() } }
        IncomingCard.pending.value = uri
        runCatching { compose.waitUntil(10_000) { allText().any { it.startsWith("Remember Asha") } } }
        assertTrue(allText().joinToString(" | "), allText().contains("Remember Asha's birthday, 19 November?"))
        assertTrue("nothing stored before Remember", runBlocking { app.container.people.people().isEmpty() })
        compose.onAllNodes(hasText("Remember")).onFirst().performClick()
        runCatching { compose.waitUntil(10_000) { allText().contains("Riyo will remember Asha's birthday") } }
        assertTrue(allText().joinToString(" | "), allText().contains("Riyo will remember Asha's birthday"))
        val moment = runBlocking { app.container.people.moments() }.single()
        assertEquals(19, moment.day); assertEquals(11, moment.month); assertNull(moment.year)
    }

    @Test fun inbox_saysSoWhenThereIsNoCard() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val uri = Uri.parse("content://com.example.gallery/photo/2")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(png) }
        compose.setContent { RiyoTheme(dark = false) { BirthdayCardInbox() } }
        IncomingCard.pending.value = uri
        runCatching { compose.waitUntil(10_000) { allText().contains("No Riyo birthday card here") } }
        assertTrue(allText().joinToString(" | "), allText().contains("No Riyo birthday card here"))
    }
}
