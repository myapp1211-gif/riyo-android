package com.riyo.app.ui.dio.freeze

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.R
import com.riyo.app.ui.theme.RiyoSerif
import com.riyo.app.ui.theme.RiyoSerifFonts
import org.robolectric.annotation.Config
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Instrument Serif (owner-approved 2026-10-17) is bundled, exposed as RiyoSerif, and is the only serif DIO/Centre use. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RiyoSerifFontTest {

    @Test fun fontResourcesResolve() {
        val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        for (id in listOf(R.font.instrument_serif_regular, R.font.instrument_serif_italic)) {
            res.openRawResource(id).use { assertTrue(it.readBytes().size in 10_000..300_000) }
        }
        val regular = Font(R.font.instrument_serif_regular)
        assertTrue(regular is ResourceFont)
    }

    @Test fun riyoSerifHasRegularAndItalic() {
        val fonts = RiyoSerifFonts
        assertEquals(2, fonts.size)
        assertTrue(fonts.any { it.style == FontStyle.Normal && it.weight == FontWeight.Normal })
        assertTrue(fonts.any { it.style == FontStyle.Italic && it.weight == FontWeight.Normal })
    }

    @Test fun headlinesUseRiyoSerifRegular() {
        val styles = listOf(
            DioFreezeType.serifHero, DioFreezeType.serifTitle, DioFreezeType.serifSheetTitle,
            DioFreezeType.serifDialHeadline, // dial home headline
            DioFreezeType.serifSituationTitle, // situation title
        )
        for (s in styles) {
            assertEquals(RiyoSerif, s.fontFamily)
            assertEquals(FontWeight.Normal, s.fontWeight) // Instrument Serif has no bold
        }
        assertEquals(34f, DioFreezeType.serifDialHeadline.fontSize.value, 0f)
        assertEquals(32f, DioFreezeType.serifSituationTitle.fontSize.value, 0f)
    }

    @Test fun noDioOrCentreSourceStillUsesPlatformSerif() {
        val root = listOf("src/main/java/com/riyo/app/ui/dio", "app/src/main/java/com/riyo/app/ui/dio").map(::File).first { it.isDirectory }
        val offenders = root.walkTopDown().filter { it.extension == "kt" }
            .filter { Regex("""FontFamily\.Serif|\bval\s+Serif\b""").containsMatchIn(it.readText()) }
            .map { it.path }.toList()
        assertTrue("platform serif still used in: $offenders", offenders.isEmpty())
    }
}
