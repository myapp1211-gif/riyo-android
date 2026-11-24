package com.riyo.app.appfix

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** App fixes 25 Nov, item 9: the READ_CONTACTS comment in the manifest names every use (comment only, no behaviour). */
class AppFixItem9ManifestCommentTest {
    private val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()

    @Test fun manifestContactsCommentNamesEveryUse() {
        val comment = Regex("<!--((?:(?!-->).)*)-->\\s*<uses-permission android:name=\"android.permission.READ_CONTACTS\"", RegexOption.DOT_MATCHES_ALL)
            .find(manifest)?.groupValues?.get(1) ?: error("no comment right above READ_CONTACTS")
        listOf("Recognise saved contacts", "birthdays", "Contacts only").forEach { assertTrue("the comment names '$it'", comment.contains(it)) }
        assertTrue("the old 'only to tell' wording is gone", !comment.contains("only to tell"))
    }
}
