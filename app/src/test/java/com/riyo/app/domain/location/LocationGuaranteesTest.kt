package com.riyo.app.domain.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * A23 guarantees that must hold for every future change: no cross-user presence or proximity in any type (A23-27, owner
 * section 9 item 5), no raw coordinate leaving the reducer, no Android/network/storage in the package, no inferred
 * home/work, payment never starts an episode, and nothing in the app can reach this package yet (tripwire).
 */
class LocationGuaranteesTest {

    private val appRoot: File = listOf(File("src"), File("app/src")).first { it.isDirectory }
    private val mainRoot = File(appRoot, "main/java")
    private val testRoot = File(appRoot, "test/java")
    private val pkgDir = File(mainRoot, "com/riyo/app/domain/location")
    private val pkgTestDir = File(testRoot, "com/riyo/app/domain/location")
    private val pkg = "com.riyo.app.domain.location"

    private val pkgFiles get() = pkgDir.listFiles { f -> f.extension == "kt" }!!.toList()

    /** Code without comments and without string literals' comment markers (KDoc may talk about what is forbidden). */
    private fun codeOf(text: String) = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { it.substringBefore("//") }

    private val topLevelNames: List<String> get() = pkgFiles.flatMap { f ->
        Regex("(?m)^(?:(?:public|internal|private) )?(?:(?:data|sealed|enum|value|fun|inline|annotation) )*(?:class|interface|object) (\\w+)")
            .findAll(codeOf(f.readText())).map { it.groupValues[1] }.toList()
    }

    private fun allClasses(): List<Class<*>> {
        fun expand(c: Class<*>): List<Class<*>> = listOf(c) + c.declaredClasses.flatMap { expand(it) }
        return topLevelNames.flatMap { expand(Class.forName("$pkg.$it")) }
    }

    // ------------------------------------------------------------------ the package exists and is what we think

    @Test fun thePackageIsNotEmpty_andHasTheExpectedParts() {
        val names = topLevelNames.toSet()
        listOf("PlaceCell", "LocationObservation", "CellObservation", "TimeBucket", "PlaceEpisode", "PlaceEpisodeReducer", "LocationCoverageState",
            "LocationIngest", "LocationRetention", "LocationActions", "PlacesPresenter", "PaymentSupport").forEach { assertTrue(it, it in names) }
    }

    // ------------------------------------------------------------------ no cross-user presence or proximity

    private val bannedMemberFragments = listOf(
        "nearby", "proximity", "peer", "encounter", "buddy", "buddies", "bluetooth", "wifi", "userid", "deviceid", "installid", "installation",
        "broadcast", "advertis", "friend", "follower", "contact", "person", "people", "otheruser", "online", "remote", "rotating", "geofence",
    )

    @Test fun noTypeHoldsCrossUserPresenceOrProximity_byName() {
        allClasses().forEach { c ->
            val names = buildList {
                add(c.simpleName)
                c.declaredFields.forEach { add(it.name) }
                c.declaredMethods.forEach { add(it.name) }
                c.declaredConstructors.forEach { k -> k.parameters.forEach { add(it.name) } }
                if (c.isEnum) c.enumConstants.forEach { add((it as Enum<*>).name) }
            }
            names.forEach { n ->
                bannedMemberFragments.forEach { b -> assertFalse("${c.name} has '$n' which contains '$b'", n.lowercase().contains(b)) }
            }
        }
    }

    @Test fun noTypeHoldsCrossUserPresenceOrProximity_bySource() {
        pkgFiles.forEach { f ->
            val code = codeOf(f.readText()).lowercase()
            bannedMemberFragments.forEach { b -> assertFalse("${f.name} mentions '$b' in code", code.contains(b)) }
        }
    }

    private val allowedTypePrefixes = listOf("java.lang.", "java.time.", "java.util.", "kotlin.", "$pkg.", "com.riyo.app.evidence.Provenance", "com.riyo.app.evidence.Confidence", "com.riyo.app.evidence.CoverageState")

    private fun typeOk(t: java.lang.reflect.Type): Boolean {
        val n = t.typeName
        if (!n.contains('.') ) return true // primitives
        return Regex("[\\w.$]+").findAll(n).map { it.value }.filter { it.contains('.') }.all { name -> allowedTypePrefixes.any { name.startsWith(it) } }
    }

    @Test fun everyFieldAndSignature_usesOnlyPlainValueTypes_noPersonDeviceOrNetworkType() {
        allClasses().filterNot { it.isAnonymousClass }.forEach { c ->
            c.declaredFields.forEach { assertTrue("${c.name}.${it.name}: ${it.genericType}", typeOk(it.genericType)) }
            c.declaredMethods.forEach { m ->
                assertTrue("${c.name}.${m.name} returns ${m.genericReturnType}", typeOk(m.genericReturnType))
                m.genericParameterTypes.forEach { assertTrue("${c.name}.${m.name} takes $it", typeOk(it)) }
            }
            c.declaredConstructors.forEach { k -> k.genericParameterTypes.forEach { assertTrue("${c.name} ctor takes $it", typeOk(it)) } }
        }
    }

    // ------------------------------------------------------------------ raw coordinates never leave the reducer

    private fun isFloating(t: Class<*>) = t == Double::class.javaPrimitiveType || t == Float::class.javaPrimitiveType || t == java.lang.Double::class.java || t == java.lang.Float::class.java

    @Test fun noTypeExposesADegreesValue_exceptThatTheObservationCanBeBuiltFromOne() {
        allClasses().forEach { c ->
            val allowedCtorOnly = c == LocationObservation::class.java
            c.declaredFields.filter { !it.isSynthetic }.forEach { f ->
                assertFalse("${c.name}.${f.name} is a floating-point field", isFloating(f.type) && !(allowedCtorOnly && Modifier.isPrivate(f.modifiers)))
            }
            c.declaredMethods.forEach { m ->
                if (c.isInterface || Modifier.isPublic(m.modifiers) || Modifier.isProtected(m.modifiers)) {
                    assertFalse("${c.name}.${m.name} returns floating-point", isFloating(m.returnType))
                    // fromDegrees is the one boundary that accepts degrees, and it returns only a cell.
                    if (!allowedCtorOnly && m.name != "fromDegrees") assertFalse("${c.name}.${m.name} takes floating-point", m.parameterTypes.any { isFloating(it) })
                }
            }
        }
        // the one boundary: degrees in, cell out
        val from = PlaceCell.Companion::class.java.declaredMethods.single { it.name == "fromDegrees" }
        assertEquals(PlaceCell::class.java, from.returnType)
    }

    @Test fun observation_hasNoPublicWayToReadItsCoordinates() {
        val c = LocationObservation::class.java
        val publicMethods = c.declaredMethods.filter { Modifier.isPublic(it.modifiers) }.map { it.name }.toSet()
        assertEquals(setOf("getAtMillis", "getSource", "toCellObservation", "toString"), publicMethods)
        assertTrue(c.declaredFields.filter { isFloating(it.type) }.all { Modifier.isPrivate(it.modifiers) })
        assertFalse("not a data class: no component functions, copy or equals", c.declaredMethods.any { it.name.startsWith("component") || it.name == "copy" })
    }

    @Test fun reducerOutput_carriesNoObservationAndNoExactTime() {
        listOf(ReducerResult::class.java, PlaceEpisode::class.java).forEach { c ->
            c.declaredFields.forEach { f -> assertFalse("${c.name}.${f.name}", f.type == LocationObservation::class.java || f.type == CellObservation::class.java) }
        }
        // a stored episode holds buckets, never an exact instant or epoch-millisecond value
        val header = File(pkgDir, "PlaceEpisode.kt").readText().substringAfter("data class PlaceEpisode(").substringBefore(") {")
        listOf(": Long", "Instant", "Millis", "Double", "Float").forEach { assertFalse("episode header has '$it'", header.contains(it)) }
        assertEquals("arrived, last seen, departed", 3, Regex(": TimeBucket").findAll(header).count())
    }

    @Test fun storedShapes_haveNoCoordinateAndTimestampTogether() {
        // A "raw fix" would be a degrees value next to an exact time. The only stored shapes are these; none has degrees.
        listOf(PlaceEpisode::class.java, PlaceLabel::class.java, CoverageDay::class.java, LocationSnapshot::class.java, PlaceCell::class.java).forEach { c ->
            assertFalse("${c.name} holds degrees", c.declaredFields.any { isFloating(it.type) })
        }
        assertEquals(setOf("latHundredths", "lonHundredths"), PlaceCell::class.java.declaredFields.filter { !Modifier.isStatic(it.modifiers) }.map { it.name }.toSet())
    }

    // ------------------------------------------------------------------ payment can never start an episode

    @Test fun nothingBuiltFromAPayment_returnsOrStartsAnEpisode() {
        allClasses().forEach { c ->
            c.declaredMethods.forEach { m ->
                val takesPayment = m.genericParameterTypes.any { it.typeName.contains("PaymentSupport") || it.typeName.contains("AttachedPayment") }
                if (takesPayment) {
                    val ret = m.genericReturnType.typeName
                    listOf("PlaceEpisode", "ReducerState", "ReducerResult", "ReducerInput", "CellObservation").forEach {
                        assertFalse("${c.name}.${m.name} takes a payment and returns $ret", Regex("\\b${pkg.replace(".", "\\.")}\\.$it\\b").containsMatchIn(ret))
                    }
                    // and it must be handed an existing episode: a payment alone can build nothing
                    if (m.name == "attach" || m.name == "classify") assertTrue(m.parameterTypes.any { it == PlaceEpisode::class.java })
                }
            }
        }
        assertEquals(setOf("Observation", "Gap"), ReducerInput::class.java.declaredClasses.map { it.simpleName }.toSet())
        PlaceEpisodeReducer::class.java.declaredConstructors.forEach { k -> assertFalse(k.parameterTypes.any { it.name.contains("Payment") }) }
        assertTrue(File(pkgDir, "PlaceEpisodeReducer.kt").readText().let { !it.contains("Payment") })
    }

    // ------------------------------------------------------------------ nothing inferred about home/work; names only from the user

    @Test fun noInferenceOfHomeWorkOrAnySensitiveCategory_inCode() {
        val banned = listOf("ishome", "iswork", "likelyhome", "likelywork", "inferhome", "inferwork", "overnight", "nighttime", "weekday", "workplace", "residence", "clinic", "worship", "hospital")
        pkgFiles.forEach { f ->
            val code = codeOf(f.readText()).lowercase()
            banned.forEach { b -> assertFalse("${f.name} contains '$b'", code.contains(b)) }
        }
    }

    @Test fun nothingTurnsAnEpisodeIntoALabelOrACategory() {
        allClasses().forEach { c ->
            c.declaredMethods.forEach { m ->
                val takesEpisode = m.genericParameterTypes.any { it.typeName.contains("PlaceEpisode") }
                val ret = m.genericReturnType.typeName
                if (takesEpisode) {
                    assertFalse("${c.name}.${m.name} derives a label or category from an episode", ret.contains("PlaceLabel") || ret.contains("PlaceCategory") || ret.contains("PlaceName"))
                }
            }
        }
    }

    @Test fun categoryList_isGenericAndHasNoCoordinates() {
        assertEquals(setOf("HOME", "WORK", "GYM", "CAFE", "SHOP", "PARK", "TRANSPORT", "OTHER"), PlaceCategory.values().map { it.name }.toSet())
        assertTrue(PlaceCategory::class.java.declaredFields.filter { !it.isEnumConstant && !Modifier.isStatic(it.modifiers) }.isEmpty())
    }

    @Test fun noCopyThatClaimsWhatHappened_inAnyStringLiteral() {
        val banned = listOf("you were at", "you went to", "visited", "stayed home", "lunch", "dinner", "met ", "shopping at")
        pkgFiles.forEach { f ->
            Regex("\"((?:[^\"\\\\\\n]|\\\\.)*)\"").findAll(codeOf(f.readText())).map { it.groupValues[1].lowercase() }.forEach { lit ->
                banned.forEach { b -> assertFalse("${f.name} literal '$lit' contains '$b'", lit.contains(b)) }
            }
        }
    }

    @Test fun provenanceOfEveryEpisode_isObservedOnly_andFixed() {
        val e = PlaceEpisode("x", PlaceCell(1, 1), TimeBucket(1), TimeBucket(1), null, EpisodeState.OPEN, AccuracyClass.COARSE, LocationSourceKind.LOCATION_COARSE)
        assertEquals(com.riyo.app.evidence.Provenance.OBSERVED, e.provenance)
        assertTrue("provenance is a getter only; it cannot be set to anything else", PlaceEpisode::class.java.declaredFields.none { it.name == "provenance" })
    }

    // ------------------------------------------------------------------ tripwire: pure and unreachable

    @Test fun packageImports_areOnlyPlainJvmAndTheThreeEvidenceEnums() {
        val allowed = listOf("java.math.", "java.time.", "kotlin.", "com.riyo.app.domain.location.", "com.riyo.app.evidence.Provenance", "com.riyo.app.evidence.Confidence", "com.riyo.app.evidence.CoverageState")
        pkgFiles.forEach { f ->
            Regex("(?m)^import ([\\w.]+)").findAll(f.readText()).map { it.groupValues[1] }.forEach { imp ->
                assertTrue("${f.name} imports $imp", allowed.any { imp.startsWith(it) })
            }
        }
    }

    @Test fun packageCode_hasNoAndroidNetworkStorageOrSensorApi() {
        val banned = listOf(
            "android.", "androidx.", "java.net", "javax.net", "okhttp", "retrofit", "java.io", "java.nio", "java.sql", "kotlinx.coroutines", "kotlinx.serialization",
            "Geocoder", "LocationManager", "FusedLocation", "ACCESS_", "Manifest", "SharedPreferences", "DataStore", "Room", "SQLite", "Parcelable",
            "Log.", "println", "System.currentTimeMillis", "Instant.now", "LocalDate.now", "Clock.system", "ZoneId.systemDefault", "Random", "UUID.randomUUID",
        )
        pkgFiles.forEach { f ->
            val code = codeOf(f.readText())
            banned.forEach { b -> assertFalse("${f.name} contains '$b'", code.contains(b)) }
        }
    }

    @Test fun nothingOutsideThePackage_referencesIt() {
        val needles = listOf("domain.location", "domain/location")
        val offenders = (mainRoot.walkTopDown() + testRoot.walkTopDown()).filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { !it.absoluteFile.startsWith(pkgDir.absoluteFile) && !it.absoluteFile.startsWith(pkgTestDir.absoluteFile) }
            .filter { f -> val t = f.readText(); needles.any { t.contains(it) } }
            .map { it.path }.toList()
        assertTrue("referenced from outside: $offenders", offenders.isEmpty())
    }

    @Test fun manifestAndResources_doNotMentionThePackage_orGainALocationPermission() {
        val main = File(appRoot, "main")
        val manifest = File(main, "AndroidManifest.xml").readText()
        assertFalse(manifest.contains("domain.location"))
        // This slice adds no permission. (Later slices change this pin deliberately, in the same reviewed commit as the permission.)
        val declared = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(manifest).map { it.groupValues[1] }.toSet()
        listOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_BACKGROUND_LOCATION", "android.permission.INTERNET", "android.permission.RECEIVE_BOOT_COMPLETED")
            .forEach { assertFalse("$it must stay undeclared in this slice", it in declared) }
        main.walkTopDown().filter { it.isFile && it.extension == "xml" && !it.path.contains("java") }.forEach {
            assertFalse(it.path, it.readText().contains("domain.location"))
        }
    }

    @Test fun noRoomSchemaOrEntityMentionsLocationEpisodes() {
        val data = File(mainRoot, "com/riyo/app/data")
        val offenders = data.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> val t = f.readText(); t.contains("place_episodes") || t.contains("PlaceEpisode") || t.contains("place_labels") }.map { it.name }.toList()
        assertTrue("storage must wait for the v30 merge-order decision: $offenders", offenders.isEmpty())
    }
}
