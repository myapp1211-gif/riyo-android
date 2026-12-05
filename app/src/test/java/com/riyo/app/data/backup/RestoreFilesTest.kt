package com.riyo.app.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RestoreFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val files by lazy { tmp.newFolder("files") }
    private val dbDir by lazy { tmp.newFolder("databases") }
    private val db by lazy { File(dbDir, "riyo.db") }
    private fun restore(t: Long = 1000L) = RestoreFiles(files, db, "riyo_db.key", "riyo_id_salt", now = { t })

    private fun current() {
        db.writeText("old db"); File(db.path + "-wal").writeText("old wal")
        File(files, "riyo_db.key").writeText("old key"); File(files, "riyo_id_salt").writeText("old salt")
    }
    private fun stage(r: RestoreFiles, ready: Boolean = true) {
        r.startStaging()
        r.stagedDb.writeText("new db"); r.stagedKey.writeText("new key"); r.stagedSalt.writeText("new salt"); r.stagedSettings.writeText("s")
        if (ready) r.markReady()
    }

    @Test fun nothingStaged_changesNothing() {
        current()
        assertFalse(restore().apply())
        assertEquals("old db", db.readText())
    }

    @Test fun notReady_isNeverApplied() {
        current(); stage(restore(), ready = false)
        assertFalse(restore().apply())
        assertEquals("old db", db.readText()); assertEquals("old key", File(files, "riyo_db.key").readText())
    }

    @Test fun ready_swapsInTheBackup_andKeepsThisPhonesFilesAside() {
        current(); stage(restore())
        assertTrue(restore().apply())
        assertEquals("new db", db.readText())
        assertFalse("the old database's WAL is not mixed with the new database", File(db.path + "-wal").exists())
        assertEquals("new key", File(files, "riyo_db.key").readText()); assertEquals("new salt", File(files, "riyo_id_salt").readText())
        val before = File(files, "restore/before-1000")
        assertEquals("old db", File(before, "riyo.db").readText()); assertEquals("old wal", File(before, "riyo.db-wal").readText())
        assertEquals("old key", File(before, "riyo_db.key").readText()); assertEquals("old salt", File(before, "riyo_id_salt").readText())
        assertEquals("s", restore().settingsWaiting!!.readText())
        restore().finish()
        assertNull(restore().settingsWaiting)
        assertTrue("kept aside after finishing", File(before, "riyo.db").exists())
    }

    @Test fun photos_areReplacedToo_andThisPhonesPhotosAreKeptAside() {
        current()
        File(files, RestoreFiles.PHOTOS_DIR).mkdirs(); File(files, "${RestoreFiles.PHOTOS_DIR}/old-uid").writeText("old photo")
        val r = restore(); stage(r)
        File(r.stagedPhotos, "new-uid").writeText("new photo")
        assertTrue(restore().apply())
        val photos = File(files, RestoreFiles.PHOTOS_DIR)
        assertEquals(listOf("new-uid"), photos.list()!!.toList())
        assertEquals("old photo", File(files, "restore/before-1000/${RestoreFiles.PHOTOS_DIR}/old-uid").readText())
    }

    @Test fun aBackupWithNoPhotos_leavesNoneOfThisPhonesPhotosInPlace() {
        current()
        File(files, RestoreFiles.PHOTOS_DIR).mkdirs(); File(files, "${RestoreFiles.PHOTOS_DIR}/old-uid").writeText("old photo")
        stage(restore())
        assertTrue(restore().apply())
        assertEquals("a photo whose Moment isn't in the backup isn't left beside it", 0, File(files, RestoreFiles.PHOTOS_DIR).list()!!.size)
        assertTrue(File(files, "restore/before-1000/${RestoreFiles.PHOTOS_DIR}/old-uid").exists())
    }

    @Test fun interruptedHalfway_isFinishedWithoutMovingTheRestoredFilesAside() {
        current(); val r = restore(); stage(r)
        // A first start moved the old database aside and the restored one in, then stopped.
        File(r.root, "before-1000").mkdirs()
        File(r.staged, RestoreFiles.MOVING).writeText("1000")
        db.renameTo(File(r.root, "before-1000/riyo.db")); File(db.path + "-wal").renameTo(File(r.root, "before-1000/riyo.db-wal"))
        r.stagedDb.renameTo(db)
        assertTrue(restore(t = 2000L).apply())
        assertEquals("new db", db.readText())
        assertEquals("new key", File(files, "riyo_db.key").readText())
        assertFalse("the same kept folder is used", File(r.root, "before-2000").exists())
        assertEquals("old key", File(r.root, "before-1000/riyo_db.key").readText())
    }

    @Test fun aFreshPhone_withNoFilesYet() {
        stage(restore())
        assertTrue(restore().apply())
        assertEquals("new db", db.readText()); assertEquals("new salt", File(files, "riyo_id_salt").readText())
    }

    @Test fun aSecondRestoreCantBeStagedWhileOneWaits() {
        stage(restore())
        try { restore().startStaging(); org.junit.Assert.fail() } catch (e: IllegalStateException) { /* expected */ }
        assertTrue(restore().waiting)
    }
}
