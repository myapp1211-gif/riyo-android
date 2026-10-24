package com.riyo.app.domain.zone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/** Structural guarantees: ZT6, ZT7, ZT9, ZT22, ZT23, the reaction vocabulary pin, and "no field can hold" cross-user location/presence/gender. */
class ZoneShapeTest {
    private val zoneDir: File = listOf(File("src/main/java/com/riyo/app/domain/zone"), File("app/src/main/java/com/riyo/app/domain/zone")).first { it.isDirectory }

    /** Every class, interface and object declared in the zone package, nested ones included. */
    private fun allZoneClasses(): List<Class<*>> {
        val top = zoneDir.listFiles { f -> f.extension == "kt" }!!.flatMap { f ->
            Regex("""(?m)^(?:[a-z]+ )*(?:class|interface|object) (\w+)""").findAll(f.readText()).map { it.groupValues[1] }.toList()
        }.map { Class.forName("com.riyo.app.domain.zone.$it") }
        fun nested(c: Class<*>): List<Class<*>> = listOf(c) + c.declaredClasses.flatMap { nested(it) }
        return top.flatMap { nested(it) }.distinct()
    }

    private fun fieldNames(c: Class<*>) = c.declaredFields.filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }.map { it.name }

    private fun zoneCode() = zoneDir.walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        .replace(Regex("(?s)/\\*.*?\\*/"), " ").lines().joinToString("\n") { it.substringBefore("//") }

    @Test fun reactionVocabularyIsExactlyResonanceIveBeenThereEcho() {
        assertEquals(listOf("RESONANCE", "IVE_BEEN_THERE", "ECHO"), ResonanceKind.values().map { it.name })
        // The owner removed these (OWNER-SECTION9-DECISIONS-1024 item 6): they must not exist as code.
        val code = zoneCode()
        listOf("MadeMeThink", "MADE_ME_THINK", "JustReading", "JUST_READING").forEach { assertFalse(it, code.contains(it)) }
    }

    @Test fun zt6_backendIsExactlyTheAllowList_noReplyDmFollowProfile() {
        val allow = setOf("publishMoment", "withdrawMoment", "fetchDaily", "react", "removeReaction", "postEcho", "withdrawEcho",
            "hideEchoOnMyMoment", "report", "block", "mute", "resetIdentity", "deleteMyData")
        val methods = ZoneBackend::class.java.declaredMethods.map { it.name }.toSet()
        assertEquals(allow, methods)
        val banned = Regex("reply|dm|message|follow|profile|follower|karma|score|leaderboard|rank|nearby|presence|online|lastseen|proximity|discover|encounter|distance|location|gender|friend|thread|mention",
            RegexOption.IGNORE_CASE)
        methods.forEach { assertFalse("banned method $it", banned.containsMatchIn(it)) }
    }

    @Test fun zt7_echoHasNoTargetEchoParentThreadOrRecipientField() {
        assertEquals(setOf("id", "momentId", "alias", "text", "postedAt", "state"), fieldNames(ZoneEcho::class.java).toSet())
        assertEquals(setOf("id", "alias", "text"), fieldNames(ZoneEchoView::class.java).toSet())
        assertEquals(setOf("momentId", "text"), fieldNames(EchoDraft::class.java).toSet())
        // An Echo is attached to a Moment id only; the id types are different classes, so an EchoId cannot be passed as a MomentId.
        assertFalse(MomentId::class.java.isAssignableFrom(EchoId::class.java))
        assertFalse(EchoId::class.java.isAssignableFrom(MomentId::class.java))
        val backendPostEcho = ZoneBackend::class.java.declaredMethods.single { it.name == "postEcho" }
        assertTrue(backendPostEcho.parameterTypes.contains(MomentId::class.java))
        assertFalse(backendPostEcho.parameterTypes.contains(EchoId::class.java))
    }

    @Test fun zt22_zt23_noFieldInAnyZoneTypeCanHoldLocationPresenceProximityOrGender() {
        val banned = Regex("lat|lng|lon|geo|coordinate|location|place|gps|distance|nearby|proximity|presence|online|lastseen|encounter|bluetooth|beacon|gender|sex|follow|karma|score|rank|leader|popular|reputation|reply|parent|thread|recipient|profile|friend",
            RegexOption.IGNORE_CASE)
        val classes = allZoneClasses()
        assertTrue("found only ${classes.size} classes", classes.size > 25)
        classes.forEach { c ->
            fieldNames(c).forEach { f ->
                // knownPlaceLabels is INPUT-only: it lets the validator flag a word in the user's own draft; it never reaches an output type.
                if (f == "knownPlaceLabels") return@forEach
                assertFalse("${c.simpleName}.$f", banned.containsMatchIn(f))
            }
            c.declaredMethods.filter { !it.isSynthetic }.forEach { m ->
                assertFalse("${c.simpleName}.${m.name}", banned.containsMatchIn(m.name) && m.name != "getKnownPlaceLabels")
            }
        }
        val outputs = listOf(ZoneMomentDraft::class.java, ApprovedZoneMoment::class.java, ZoneMomentView::class.java, ZoneEcho::class.java, ZoneEchoView::class.java, DailyFeed::class.java, ZonePreview::class.java)
        outputs.forEach { c -> assertTrue(c.simpleName, fieldNames(c).none { it.contains("place", true) || it.contains("people", true) || it.contains("location", true) }) }
    }

    @Test fun zt9_countersExistOnlyPerMoment_noPerPersonTotalAnywhere() {
        assertEquals(setOf("resonance", "beenThere", "echoes"), fieldNames(MomentCounters::class.java).toSet())
        assertEquals(setOf("resonance", "beenThere", "echoes"), fieldNames(MomentCounterView::class.java).toSet())
        // No type that carries an alias or identity also carries a plain number.
        val identityTypes = setOf(ZoneAlias::class.java, ZoneKey::class.java, ZoneKeyHash::class.java)
        allZoneClasses().filter { it != MomentCounters::class.java }.forEach { c ->
            val fs = c.declaredFields.filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            if (fs.any { it.type in identityTypes }) {
                val numeric = fs.filter { it.type == Int::class.javaPrimitiveType || it.type == Long::class.javaPrimitiveType || it.type == Double::class.javaPrimitiveType }
                assertTrue("${c.simpleName} carries an identity and a number: ${numeric.map { it.name }}", numeric.isEmpty())
            }
        }
        // Feed candidates have no counter-derived ordering input.
        assertTrue(fieldNames(FeedCandidate::class.java).none { it.contains("count", true) || it.contains("reaction", true) || it.contains("resonance", true) })
    }

    @Test fun nothingInZoneImportsOutsideTheAllowList() {
        val allowed = listOf("java.time.", "java.security.MessageDigest", "kotlin.")
        zoneDir.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            f.readLines().filter { it.startsWith("import ") }.map { it.removePrefix("import ").trim() }.forEach { imp ->
                assertTrue("${f.name} imports $imp", allowed.any { imp.startsWith(it) } || imp.startsWith("com.riyo.app.domain.zone."))
            }
        }
    }
}
