package com.riyo.app.ui.dio.dial

import com.riyo.app.ui.dio.dial.home.DioLookType
import org.junit.Assert.assertTrue
import org.junit.Test

/** The accessibility floors of the one-screen page: secondary text at least 11 sp, primary text at least 12 sp, at font scale 1.0. */
class DioLookTypeTest {
    @Test fun everyStyleKeepsItsFloor() {
        DioLookType.all.forEach { (name, style, primary) ->
            val sp = style.fontSize.value
            val floor = if (primary) DioLookType.PRIMARY_MIN else DioLookType.SECONDARY_MIN
            assertTrue("$name is $sp sp, floor $floor", sp >= floor)
        }
    }
}
