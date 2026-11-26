package com.riyo.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.StorageProblem
import com.riyo.app.data.local.DatabaseStorage
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.StorageFailure
import com.riyo.app.storageScreen
import com.riyo.app.ui.screens.KEY_LOSS_NOTICE_BODY
import com.riyo.app.ui.screens.KEY_LOSS_NOTICE_TITLE
import com.riyo.app.ui.screens.SALT_NOTICE_TITLE
import com.riyo.app.ui.screens.StorageNotices
import com.riyo.app.ui.screens.saltNoticeBody
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/**
 * Notices build (0.61.2/119; owner, L2484 item 2): X2 b, the one-time "Riyo started fresh" card after a confirmed Start fresh from
 * KEY_LOST, and Y5 a, the one-time notice when Riyo's private matching code (the ID salt) was replaced. Both with the wording the
 * owner approved by name (L2483 item 4), no Settings line. X2-4, X2-5, Y5-1, Y5-4, and the Start fresh wiring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class StorageNoticesTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val prefs get() = context.getSharedPreferences(DatabaseStorage.PREFS, 0)
    private val at = 1_795_713_300_000L                                         // 26 Nov 2026 22:45 IST (27 Nov at UTC+14)

    @Before fun clean() {
        prefs.edit().clear().commit()
        context.getSharedPreferences("riyo_erase", 0).edit().clear().commit()  // no Erase report card
    }
    @After fun tidy() = clean()

    private fun show() = compose.setContent { RiyoTheme(dark = false) { StorageNotices() } }

    // ------------------------------------------------------------ the approved words, exactly (L2483 item 4)

    @Test fun theWordsAreExactlyTheApprovedOnes() {
        assertEquals("Riyo started fresh", KEY_LOSS_NOTICE_TITLE)
        assertEquals("You chose Start fresh because Riyo's encryption key was no longer available on this phone, so Riyo's previous history " +
            "couldn't be opened. It was deleted: notification history, rules and reminders, what Riyo learned from your notifications, Lio " +
            "memories, people, moments and relationship notes, your profile, Fio history, the Life Mirror, and the subscriptions and AutoPay " +
            "you kept.", KEY_LOSS_NOTICE_BODY)
        assertEquals("Some earlier answers may come back", SALT_NOTICE_TITLE)
        assertEquals("To recognise people and bills without keeping their names or card numbers, Riyo uses a private code that stays on " +
            "this phone. On 26 November 2026 that code could no longer be opened, so Riyo made a new one. Nothing you wrote was deleted. But " +
            "Riyo can no longer match some earlier answers to what they were about: an offer you said \"Not now\" to, a pattern you asked " +
            "Riyo to forget, or a \"Same bill?\" question may come back once, and for a few weeks Riyo may count the same person twice.",
            saltNoticeBody(at, ZoneId.of("Asia/Kolkata")))
        assertTrue("the date is the day where the phone is", saltNoticeBody(at, ZoneId.of("Pacific/Kiritimati")).contains("On 27 November 2026 that code"))
    }

    // ------------------------------------------------------------ X2 b

    @Test fun x2_4_aRecordedStartFresh_showsTheCardOnce_andOkRemovesTheCardAndTheRecord() {
        prefs.edit().putLong("data_lost_at", at).commit()
        show()
        compose.onNodeWithText(KEY_LOSS_NOTICE_TITLE).assertExists()
        compose.onNodeWithText(KEY_LOSS_NOTICE_BODY).assertExists()
        compose.onNodeWithText(SALT_NOTICE_TITLE).assertDoesNotExist()
        compose.onNodeWithText("OK").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(KEY_LOSS_NOTICE_TITLE).assertDoesNotExist()
        assertFalse("the record goes with the card", prefs.contains("data_lost_at"))
    }

    @Test fun x2_5_y5_1_noRecord_noCard() {
        show()
        compose.onNodeWithText(KEY_LOSS_NOTICE_TITLE).assertDoesNotExist()
        compose.onNodeWithText(SALT_NOTICE_TITLE).assertDoesNotExist()
        compose.onNodeWithText("OK").assertDoesNotExist()
    }

    @Test fun x2_onlyTheKeyLostStartFresh_isMarkedToBeRecorded() {
        StorageFailure.entries.forEach { k ->
            val c = storageScreen(StorageProblem(k, "")).confirm
            assertEquals("$k", k == StorageFailure.KEY_LOST, c?.afterKeyLoss == true)
        }
        // SD-1 after 7 days (the explicit Erase) records nothing: the data could still be opened.
        listOf(StorageFailure.CONVERSION_PENDING, StorageFailure.CONVERSION_FAILED, StorageFailure.CONVERSION_INTERRUPTED, StorageFailure.INSUFFICIENT_STORAGE).forEach { k ->
            val s = storageScreen(StorageProblem(k, "", stuckSince = 0L), now = DatabaseStorage.RECOVERY_WINDOW_MS + 1)
            assertEquals("$k stuck", "Erase", s.confirm?.action); assertFalse("$k stuck", s.confirm!!.afterKeyLoss)
        }
        assertEquals("the KEY_LOST confirmation itself is unchanged", "Start fresh", storageScreen(StorageProblem(StorageFailure.KEY_LOST, "")).confirm?.action)
    }

    // ------------------------------------------------------------ Y5 a

    @Test fun y5_4_aRecordedReplacement_showsTheNoticeWithItsDate_andOkRemovesItAndTheRecordOfIt() {
        prefs.edit().putLong(IdHash.SALT_RESET, at).putInt("salt_reset_count", 1).commit()
        show()
        compose.onNodeWithText(SALT_NOTICE_TITLE).assertExists()
        compose.onNodeWithText(saltNoticeBody(at)).assertExists()
        compose.onNodeWithText(KEY_LOSS_NOTICE_TITLE).assertDoesNotExist()
        compose.onNodeWithText("OK").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(SALT_NOTICE_TITLE).assertDoesNotExist()
        assertNull("told: not shown again", DatabaseStorage(context).saltReplacedUnseen)
        assertEquals(1, prefs.getInt("salt_reset_seen_count", 0))
    }

    @Test fun y5_anOldRecordWithoutACount_showsNoNotice() {
        prefs.edit().putLong(IdHash.SALT_RESET, at).commit()
        show()
        compose.onNodeWithText(SALT_NOTICE_TITLE).assertDoesNotExist()
    }

    @Test fun bothNotices_showTogether_eachWithItsOwnOk() {
        prefs.edit().putLong("data_lost_at", at).putLong(IdHash.SALT_RESET, at).putInt("salt_reset_count", 1).commit()
        show()
        compose.onNodeWithText(KEY_LOSS_NOTICE_TITLE).assertExists()
        compose.onNodeWithText(SALT_NOTICE_TITLE).assertExists()
        compose.onAllNodesWithText("OK").assertCountEquals(2)
    }
}
