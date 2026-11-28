package com.riyo.app.rio.n03

import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.TestDbIo
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MemorySource
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import com.riyo.app.domain.people.Person
import com.riyo.app.ui.PeopleViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

/**
 * Rio N-03, Add someone's one write (build line of 28 Nov 2026, option 1): "Add {name}" saves the person, their labels and
 * their day through PeopleRepository.inOneWrite, as one database write, all or nothing. Through the real app container.
 * Made-up names, labels and dates only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioPeopleOneWriteTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private var vm: PeopleViewModel? = null

    @After fun settle() {
        vm?.viewModelScope?.cancel()
        runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        TestDbIo.awaitIdle()
    }

    private val birthday get() = MomentParser.parse("Lumi's birthday 12 June", LocalDate.of(2026, 11, 25)) as MomentParser.Parsed

    @Test fun addSomeone_savesThePersonTheirLabelsInOrderAndTheirDay_throughInOneWrite() {
        val c = app.container
        val before = runBlocking { c.people.people().size }
        val model = PeopleViewModel(c, readsContacts = false).also { vm = it }
        var done: Long? = null
        model.addSomeone("Lumi", listOf("school friend", "cousin"), birthday) { done = it }
        val end = System.currentTimeMillis() + 10_000
        while (done == null && System.currentTimeMillis() < end) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        val id = done ?: return fail("Add someone never finished")
        runBlocking {
            val people = c.people.people()
            assertEquals("exactly one person added", before + 1, people.size)
            val lumi = people.single { it.id == id }
            assertEquals("Lumi", lumi.name); assertEquals(MemorySource.USER, lumi.source); assertFalse(lumi.hidden)
            assertEquals("the labels, in the order added", listOf("school friend", "cousin"), c.relationships.get(lumi.uid)!!.labels)
            val day = c.people.moments().single { it.personId == id }
            assertEquals(MomentKind.BIRTHDAY, day.kind); assertEquals(6, day.month); assertEquals(12, day.day); assertTrue(day.recurring)
        }
    }

    @Test fun inOneWrite_isAllOrNothing_aFailureAfterThePersonTheLabelAndTheDayLeavesNoneOfThem() {
        val c = app.container
        val before = runBlocking { c.people.people().map { it.id }.toSet() }
        var pid = 0L; var uid = ""
        val failed = runCatching {
            runBlocking {
                c.people.inOneWrite {
                    pid = c.people.addPerson(Person(name = "Lumi"))
                    uid = c.people.people().first { it.id == pid }.uid
                    assertTrue("the label is taken inside the write", c.relationships.addRelationshipLabel(uid, "school friend"))
                    val d = birthday
                    c.people.addMoment(LifeMoment(personId = pid, kind = d.kind, title = d.title, month = d.month, day = d.day, year = d.year, recurring = d.recurring))
                    assertNotNull("inside the write, the day is there", c.people.moments().firstOrNull { it.personId == pid })
                    throw IllegalStateException("a storage failure after every part was written")
                }
            }
        }
        assertTrue("the failure reaches the caller", failed.exceptionOrNull() is IllegalStateException)
        assertTrue("the write did run", pid != 0L && uid.isNotBlank())
        runBlocking {
            assertEquals("no person is left", before, c.people.people().map { it.id }.toSet())
            assertNull("no label is left", c.relationships.get(uid))
            assertTrue("no day is left", c.people.moments().none { it.personId == pid })
            // The store is not left inside a transaction: the next write works and returns the block's value.
            val next = c.people.inOneWrite { c.people.addPerson(Person(name = "Juno")) }
            assertEquals("Juno", c.people.people().single { it.id == next }.name)
        }
    }
}
