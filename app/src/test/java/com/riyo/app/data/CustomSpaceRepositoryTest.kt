package com.riyo.app.data

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.SpaceAccents
import com.riyo.app.domain.model.SpaceIcons
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.domain.model.SpaceNameCheck
import com.riyo.app.domain.model.SpaceNames
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CustomSpaceRepositoryTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private suspend fun spaces() = f.repo.observeCustomSpaces().first()

    @Test fun createGivesAStableCustomIdAndKeepsDefaults() = runBlocking {
        val (check, space) = f.repo.createSpace("  Clients  ", icon = "briefcase", accent = "blue")
        assertTrue(check is SpaceNameCheck.Ok)
        assertNotNull(space)
        assertTrue(SpaceIds.isCustom(space!!.id))
        assertEquals("Clients", space.name)
        assertEquals("briefcase", space.icon)
        assertEquals(listOf(space), spaces())
        assertEquals(10, Category.entries.size)               // default Spaces untouched
    }

    @Test fun unknownIconOrAccentFallsBackSafely() = runBlocking {
        val space = f.repo.createSpace("Family", icon = "not-an-icon", accent = "neon").second!!
        assertEquals(SpaceIcons.DEFAULT, space.icon)
        assertEquals(SpaceAccents.DEFAULT, space.accent)
    }

    @Test fun createWithoutAColourPicksDistinctOnesFromThePalette() = runBlocking {
        val a = f.repo.createSpace("Family").second!!
        val b = f.repo.createSpace("Clients").second!!
        val c = f.repo.createSpace("Health").second!!
        assertEquals(3, setOf(a.accent, b.accent, c.accent).size)
        assertTrue(listOf(a, b, c).all { it.accent in SpaceAccents.ALL })
    }

    @Test fun defaultSpacesCannotBeDeletedOrDuplicated() = runBlocking {
        val item = f.ingest("com.whatsapp", "WhatsApp", "Amma", "Call me", sender = "Amma")
        Category.entries.forEach { f.repo.deleteSpace(it.name) }             // every default: no-op
        assertEquals(Category.PERSONAL.name, f.get(item).spaceId)
        Category.entries.forEach { c ->
            assertEquals(SpaceNameCheck.SameAsDefault(c), f.repo.createSpace(c.label).first)
        }
        assertTrue(spaces().isEmpty())
    }

    @Test fun renameKeepsIdAndRejectsDuplicates() = runBlocking {
        val a = f.repo.createSpace("Clients").second!!
        f.repo.createSpace("Family")
        assertTrue(f.repo.renameSpace(a.id, "Customers") is SpaceNameCheck.Ok)
        assertEquals("Customers", spaces().first { it.id == a.id }.name)
        assertTrue(f.repo.renameSpace(a.id, "family") is SpaceNameCheck.SameAsCustom)
        assertTrue(f.repo.renameSpace(a.id, "customers") is SpaceNameCheck.Ok)     // its own name, different case
    }

    @Test fun duplicateNamesAreRefusedIncludingDefaultsAndAliases() = runBlocking {
        f.repo.createSpace("Investments")
        assertTrue(f.repo.createSpace("investments ").first is SpaceNameCheck.SameAsCustom)
        val finance = f.repo.createSpace("Finance").first
        assertEquals(SpaceNameCheck.SameAsDefault(Category.FINANCE), finance)     // "Finance" ≈ Money
        assertEquals(SpaceNameCheck.SameAsDefault(Category.WORK), f.repo.createSpace("WORK").first)
        assertEquals(SpaceNameCheck.Blank, f.repo.createSpace("   ").first)
        assertEquals(SpaceNameCheck.TooLong, f.repo.createSpace("x".repeat(SpaceNames.MAX_LENGTH + 1)).first)
        assertEquals(1, spaces().size)
    }

    @Test fun appearanceCanChange() = runBlocking {
        val a = f.repo.createSpace("Health").second!!
        f.repo.setSpaceAppearance(a.id, "health", "green")
        val updated = spaces().single()
        assertEquals("health", updated.icon)
        assertEquals("green", updated.accent)
        assertTrue(updated.updatedAt >= a.updatedAt)
    }

    @Test fun reorderMovesOnePlace() = runBlocking {
        val a = f.repo.createSpace("A space").second!!
        val b = f.repo.createSpace("B space").second!!
        val c = f.repo.createSpace("C space").second!!
        f.repo.moveSpace(c.id, -1)
        assertEquals(listOf(a.id, c.id, b.id), spaces().map { it.id })
        f.repo.moveSpace(a.id, -1)                                   // already first: no change
        assertEquals(listOf(a.id, c.id, b.id), spaces().map { it.id })
        f.repo.moveSpace(a.id, +1)
        assertEquals(listOf(c.id, a.id, b.id), spaces().map { it.id })
    }

    @Test fun disableAndDelete() = runBlocking {
        val a = f.repo.createSpace("Clients").second!!
        f.repo.setSpaceEnabled(a.id, false)
        assertFalse(spaces().single().enabled)
        f.repo.setSpaceEnabled(a.id, true)
        assertTrue(spaces().single().enabled)
        f.repo.deleteSpace(a.id)
        assertTrue(spaces().isEmpty())
        f.repo.deleteSpace(Category.WORK.name)                       // defaults can't be deleted: no-op
        assertEquals(10, Category.entries.size)
    }
}
