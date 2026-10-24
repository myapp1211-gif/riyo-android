package com.riyo.app.domain.zone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

/** ZT4 (alias only from the injected random source and the word list), ZT5 (deny list; not user-typable), and identity separation. */
class ZoneIdentityAliasTest {
    @Test fun zt4_aliasUsesOnlyTheInjectedRandomAndWordList() {
        val a = AliasGenerator.generate(SeededZoneRandom(1))
        val b = AliasGenerator.generate(SeededZoneRandom(1))
        assertEquals("same random source gives the same alias (pure function)", a, b)
        val r = SeededZoneRandom(2)
        AliasGenerator.generate(r)
        assertTrue("the injected source was consulted", r.draws >= 2)
        val words = a.text.split(" ")
        assertTrue(words[0] in AliasWords.adjectives && words[1] in AliasWords.nouns)
    }

    @Test fun suffixIsOptionalAndRandomFromTheSameSource() {
        val plain = AliasGenerator.generate(SeededZoneRandom(3), withSuffix = false)
        assertEquals(2, plain.text.split(" ").size)
        val suffixed = AliasGenerator.generate(SeededZoneRandom(3), withSuffix = true)
        assertEquals(3, suffixed.text.split(" ").size)
        assertTrue(suffixed.text.split(" ")[2].all { it.isDigit() })
    }

    @Test fun offerReturnsDistinctChoices() {
        val offered = AliasGenerator.offer(SeededZoneRandom(5), 3)
        assertEquals(3, offered.size)
        assertEquals(3, offered.map { it.text }.toSet().size)
    }

    @Test fun zt5_poolContainsNoDeniedOrReservedWord_andIsLargeEnough() {
        val all = AliasWords.adjectives + AliasWords.nouns
        assertTrue(AliasWords.adjectives.size >= 20 && AliasWords.nouns.size >= 20)
        all.forEach { w ->
            assertTrue("$w must be a single capitalised word", Regex("[A-Z][a-z]+").matches(w))
            assertFalse("$w is denied", AliasWords.isDenied(w))
        }
        listOf("Riyo", "Admin", "Moderator", "Support", "Zone", "Lio", "Staff", "Official").forEach { assertTrue(it, AliasWords.isDenied(it)) }
        assertTrue(AliasWords.isDenied("admin"))
        assertTrue(AliasWords.isDenied("R1yo".replace('1', 'i')))
        assertEquals("no duplicates", all.size, all.toSet().size)
    }

    @Test fun zt5_aliasIsNotUserTypable() {
        // No public constructor; text can only be accepted if it is a pool combination.
        ZoneAlias::class.java.declaredConstructors.filter { !it.isSynthetic }.forEach { assertFalse("public ctor ${it}", Modifier.isPublic(it.modifiers)) }
        assertNull(AliasGenerator.parse("Riyo Admin"))
        assertNull(AliasGenerator.parse("Priya Sharma"))
        assertNull(AliasGenerator.parse("Quiet Cedar; DROP"))
        assertNull(AliasGenerator.parse(""))
        val real = AliasGenerator.generate(SeededZoneRandom(9))
        assertEquals(real, AliasGenerator.parse(real.text))
        assertNotNull(AliasGenerator.parse(AliasGenerator.generate(SeededZoneRandom(9), true).text))
    }

    @Test fun zoneKeyIsRandomFromTheInjectedSource_andNeverFromAnythingElse() {
        val r1 = SeededZoneRandom(11)
        val k1 = ZoneKey.generate(r1)
        assertTrue(r1.draws >= 1)
        assertEquals(k1.hash(), ZoneKey.generate(SeededZoneRandom(11)).hash())
        assertNotEquals(k1.hash(), ZoneKey.generate(SeededZoneRandom(12)).hash())
        assertEquals(64, k1.hash().hex.length)
        assertFalse(k1.toString().contains(k1.hash().hex))
        assertEquals("ZoneKey(redacted)", k1.toString())
    }

    @Test fun zoneKeyCannotBeConvertedFromOrToOtherIdentities() {
        // Only way in: generate(ZoneRandom). Only way out: hash() to the one-way ZoneKeyHash. No String/ByteArray/Long constructor or factory.
        ZoneKey::class.java.declaredConstructors.filter { !it.isSynthetic }.forEach { assertFalse(Modifier.isPublic(it.modifiers)) }
        val factories = ZoneKey.Companion::class.java.declaredMethods.filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }
        assertEquals(listOf("generate"), factories.map { it.name })
        assertEquals(listOf(ZoneRandom::class.java), factories.single().parameterTypes.toList())
        val publicMembers = ZoneKey::class.java.declaredMethods.filter { Modifier.isPublic(it.modifiers) && it.name !in setOf("equals", "hashCode", "toString") && !it.isSynthetic }
        assertEquals(listOf("hash"), publicMembers.map { it.name })
        assertEquals(ZoneKeyHash::class.java, publicMembers.single().returnType)
        // Distinct, unrelated types.
        val types = listOf(ZoneKey::class.java, ZoneKeyHash::class.java, MomentId::class.java, EchoId::class.java, MemoryRef::class.java, ZoneAlias::class.java)
        types.forEach { a -> types.filter { it != a }.forEach { b -> assertFalse("${a.simpleName} -> ${b.simpleName}", b.isAssignableFrom(a)) } }
    }
}
