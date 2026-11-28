package com.riyo.app.look2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L2-T5 (Look 2 plan R5 section 4; sheet R10 test 6): each of the 23 RiyoLucide paths equals the design preview's Icons.kt
 * (897ea51) character for character, read from a test-resource copy whose sha256 is checked; `network` is the named exception
 * (the designers' three-round-node variant, which is what the preview itself draws). No other path is in the app (the two
 * tile-row icons wait for the owner's own Lio top navigation build line). Icon sizes on Look 1 files stay at or under 24 dp,
 * except the tiles' 28 and the Mio locked glyph's 40.
 */
class Look2IconsTest {
    private val previewSha = "b09fd004e9db5fe54cb63f219142896e141aaa25f83c3f2d45f94451c7614092"
    private val preview get() = Look2Source.resource("preview_Icons.kt.txt")
    private val ours get() = Look2Source.src("ui/design/RiyoLucide.kt")
    private val names = listOf("BellRing", "Focus", "Sun", "Network", "House", "Wallet", "Users", "Info", "ChevronLeft", "X", "ListIcon",
        "ArrowLeft", "ChevronRight", "Plus", "Search", "Check", "Pencil", "Trash", "Star", "Image", "Construction", "ArrowRight", "FileText")

    @Test fun theResourceIsThePreviewsIconsKt() {
        assertEquals(previewSha, Look2Source.sha256(preview))
    }

    @Test fun the23Paths_equalThePreviews_characterForCharacter() {
        val p = Look2Icons.parse(preview.readText()); val o = Look2Icons.parse(ours)
        assertEquals("the preview has the 23", names, p.map { it.member })
        assertEquals("RiyoLucide has exactly the 23, in the preview's order", names, o.map { it.member })
        assertEquals(emptyList<String>(), Look2Icons.diff(p, o))
        // network is the named exception: the preview's own three-round-node variant (Icons.kt:56-63), so it equals the preview too.
        val net = o.single { it.member == "Network" }
        assertTrue(net.args.contains("circle(12f, 5f, 3f)") && net.args.contains("circle(5f, 19f, 3f)") && net.args.contains("circle(19f, 19f, 3f)"))
        // The builder: 24 x 24, stroke 1.75, round caps and joins, no fill (the preview's Icons.kt:15-31, the same text).
        val builder = Regex("""private fun icon\(name: String, vararg paths: String\): ImageVector \{.*?\n    }""", RegexOption.DOT_MATCHES_ALL)
        assertEquals(builder.find(preview.readText().replace("\r\n", "\n"))!!.value, builder.find(ours)!!.value)
        val circle = "private fun circle(cx: Float, cy: Float, r: Float) = \"M\${cx - r} \${cy}a\$r \$r 0 1 0 \${2 * r} 0a\$r \$r 0 1 0 \${-2 * r} 0\""
        assertTrue(preview.readText().contains(circle)); assertTrue(ours.contains(circle))
    }

    @Test fun noOtherPathEntersTheApp() {
        // Only RiyoLucide declares Lucide paths; no other file builds an ImageVector from path data.
        val others = Look2Source.ktFiles().filter { Look2Source.rel(it) != "ui/design/RiyoLucide.kt" }
            .filter { Look2Source.code(it.readText()).contains("= icon(\"") && Look2Source.code(it.readText()).contains("addPathNodes") }
        assertTrue("other Lucide builders: ${others.map { Look2Source.rel(it) }}", others.isEmpty())
        assertEquals(23, Regex("""\bval \w+ = icon\(""").findAll(ours).count())
    }

    /** Sizes of RiyoLucide icons at their call sites on Look 1 files: none above 24 dp, except 28 (tiles) and 40 (the Mio locked glyph). */
    private fun oversized(text: String): List<String> =
        Regex("""RiyoLucide\.\w+[^\n]*?size\((\d+)\.dp\)""").findAll(text).map { it.groupValues[1].toInt() }
            .filter { it > 24 && it != 28 && it != 40 }.map { "$it dp" }.toList()

    @Test fun iconSizes_onLook1Files_areAtOrUnder24() {
        val hits = Look2Source.ktFiles().flatMap { f -> oversized(Look2Source.code(f.readText())).map { "${Look2Source.rel(f)}: $it" } }
        assertTrue(hits.joinToString(), hits.isEmpty())
    }

    // ------------------------------------------------------------------ negative controls

    @Test fun control_aOneCharacterChangeInAPath_fails() {
        val doctored = ours.replace("\"M12 8v4\"", "\"M12 8v5\"")
        assertFalse(doctored == ours)
        assertEquals(listOf("changed Network"), Look2Icons.diff(Look2Icons.parse(preview.readText()), Look2Icons.parse(doctored)))
    }

    @Test fun control_aPlanted24thMember_fails() {
        val doctored = ours.replace("    val FileText = icon(", "    val Leaf = icon(\"leaf\", \"M2 2l20 20\")\n    val FileText = icon(")
        assertEquals(listOf("extra Leaf"), Look2Icons.diff(Look2Icons.parse(preview.readText()), Look2Icons.parse(doctored)))
    }

    @Test fun control_a26dpTopBarIcon_fails() {
        assertEquals(listOf("26 dp"), oversized("Icon(com.riyo.app.ui.design.RiyoLucide.ArrowLeft, null, modifier = Modifier.size(26.dp))"))
        assertTrue(oversized("Icon(RiyoLucide.ArrowLeft, null, modifier = Modifier.size(22.dp))").isEmpty())
    }
}

/** L2-T6 (sheet R10 test 5): the preview's Lucide licence, bundled byte for byte (ISC and the Feather MIT notice). */
class Look2LicenceTest {
    private val sha = "cf539554784be3fcedfe312ee6041357c83f557bd944a154996d1ce2ad4dccf5"
    private val file get() = java.io.File(Look2Source.app, "src/main/assets/licenses/Lucide-ISC.txt")

    @Test fun theLicenceIsThePreviewsFile_byteForByte() {
        assertTrue(file.isFile)
        assertEquals(sha, Look2Source.sha256(file))
        val t = file.readText()
        assertTrue(t.contains("ISC")); assertTrue(t.contains("The Feather portions (MIT License)"))
        // It sits beside the two font licences.
        listOf("Manrope-OFL.txt", "InstrumentSerif-OFL.txt").forEach { assertTrue(it, java.io.File(file.parentFile, it).isFile) }
    }

    @Test fun control_aCopyWithItsTrailingNewlineRemoved_fails() {
        val bytes = file.readBytes()
        assertEquals('\n'.code.toByte(), bytes.last())
        val cut = bytes.copyOf(bytes.size - 1)
        val got = java.security.MessageDigest.getInstance("SHA-256").digest(cut).joinToString("") { "%02x".format(it) }
        assertFalse(got == sha)
    }
}
