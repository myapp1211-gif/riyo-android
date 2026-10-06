package com.riyo.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Cloud-readiness G3: Compose screens and ViewModels never hold a Room row or a DAO; tables are reached through the
 * repositories. The one accepted exception is Erase Everything, which is Riyo Core and needs the database itself.
 */
class StorageBoundaryTest {
    private val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
    private val local = File(src, "com/riyo/app/data/local")
    private val ui = File(src, "com/riyo/app/ui")

    private fun code(f: File) = f.readLines().filterNot { it.trim().startsWith("*") || it.trim().startsWith("//") }

    @Test fun theUiNeverUsesARoomEntityOrDao() {
        val types = local.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            Regex("""(?:data class|class|interface)\s+(\w+(?:Entity|Dao))\b""").findAll(f.readText()).map { it.groupValues[1] }
        }.toSet()
        assertTrue("sanity: entities and DAOs found", types.contains("MirrorStatementEntity") && types.contains("StatsDao"))
        val uses = ui.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            code(f).filter { line -> types.any { Regex("""\b$it\b""").containsMatchIn(line) } }.map { "${f.name}: ${it.trim()}" }
        }.toList()
        assertTrue("UI code using storage types:\n" + uses.joinToString("\n"), uses.isEmpty())
    }

    @Test fun theUiReachesTheDatabaseOnlyToEraseEverything() {
        val uses = ui.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            code(f).filter { Regex("""\bc\.database\b|container\.database\b""").containsMatchIn(it) }.map { "${f.name}: ${it.trim()}" }
        }.toList()
        assertEquals(uses.joinToString("\n"), 1, uses.size)
        assertTrue(uses.single(), uses.single().contains("EraseEverything("))
    }
}
