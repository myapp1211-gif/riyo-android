package com.riyo.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** About and the pilot report show [BuildConfigInfo]; it must match the build (session 24: About said 0.31.0 on 0.37.3). */
class BuildConfigInfoTest {
    @Test fun versionLabel_matchesTheBuild() {
        val gradle = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.exists() }.readText()
        val name = Regex("""versionName = "([^"]+)"""").find(gradle)!!.groupValues[1]
        val code = Regex("""versionCode = (\d+)""").find(gradle)!!.groupValues[1].toInt()
        assertEquals(name, BuildConfigInfo.VERSION)
        assertEquals(code, BuildConfigInfo.VERSION_CODE)
    }
}
