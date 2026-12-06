package com.riyo.app.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Contract v2.3 #53: a voice note is never written as plain audio, never transcribed or analysed, and the microphone is asked for
 * only from the Riyo access screen (never at onboarding). Reads sources only.
 */
class VoiceNotesScanTest {
    private val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private fun code(rel: String) = root.resolve(rel).readText().replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test fun recordingAndPlaying_touchNoFile_andNeverLookInsideTheAudio() {
        val v = code("service/VoiceNotes.kt")
        // setOutputFile( is the recorder writing into the pipe, not a file: only a java.io.File or a file stream is refused.
        listOf("""\bFile\(""", "FileOutputStream", "cacheDir", "filesDir", "createTempFile", "openFileOutput").forEach { assertFalse("VoiceNotes uses $it", Regex(it).containsMatchIn(v)) }
        assertTrue("the recorder's output is the pipe", v.contains("setOutputFile(write.fileDescriptor)"))
        assertTrue("recorded into a pipe", v.contains("ParcelFileDescriptor.createPipe()"))
        assertTrue("played from memory", v.contains("MediaDataSource"))
        val all = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        listOf("SpeechRecognizer", "RecognizerIntent", "Visualizer", "getMaxAmplitude", "AudioRecord(").forEach { assertFalse("Riyo uses $it", all.contains(it)) }
    }

    @Test fun theMicrophoneIsNeverOfferedAtOnboarding() {
        val onboarding = code("ui/screens/OnboardingScreen.kt")
        assertTrue(onboarding.contains("it != com.riyo.app.domain.access.AccessKind.MICROPHONE"))
    }
}
