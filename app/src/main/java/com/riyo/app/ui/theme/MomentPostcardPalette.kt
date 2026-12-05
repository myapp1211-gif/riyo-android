package com.riyo.app.ui.theme

/**
 * v1.1 Moments bundle: the Moment postcard's colours (an image drawn off screen, so ARGB ints, not Compose colours). Kept here
 * with Riyo's other colour values; the postcard draws only from this palette.
 */
internal object MomentPostcardPalette {
    val nightTop = 0xFF14292B.toInt(); val nightBottom = 0xFF24403F.toInt()
    val dawnTop = 0xFFF6DCC6.toInt(); val dawnBottom = 0xFFF8EFE4.toInt()
    val dayTop = 0xFFE6F2EF.toInt(); val dayBottom = 0xFFF7F1E7.toInt()
    val duskTop = 0xFFF2CFB2.toInt(); val duskBottom = 0xFFF6E4D3.toInt()
    const val sunGlow = 0x55F6B26B
    const val sunGlowEdge = 0x00F6B26B
    val sun = 0xFFF2B36E.toInt()
    val moonNight = 0xFFF3EBDD.toInt(); val moonDay = 0xFFFBF5EA.toInt()
    val waveFarNight = 0xFF2E5150.toInt(); val waveFarDay = 0xFFA9D3C8.toInt()
    val waveMidNight = 0xFF22403F.toInt(); val waveMidDay = 0xFF5AA79C.toInt()
    val waveNearNight = 0xFF17302F.toInt(); val waveNearDay = 0xFF2F7E77.toInt()
    val inkNight = 0xFFF3EBDD.toInt(); val inkDay = 0xFF1E2B2A.toInt()
    val softNight = 0xFFBFCBC6.toInt(); val softDay = 0xFF4A5856.toInt()
    val brandNight = 0xFFA9D3C8.toInt(); val brandDay = 0xFF2F7E77.toInt()
}
